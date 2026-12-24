// Everything shown here comes from three files: the recorded run, the published benchmark
// and the OpenAPI description. No result is written into this page by hand.

const $ = id => document.getElementById(id);
const REPLAY_SECONDS = 9;

function element(tag, props = {}, ...children) {
  const node = Object.assign(document.createElement(tag), props);
  node.append(...children);
  return node;
}

async function load(path) {
  const response = await fetch(path);
  if (!response.ok) throw new Error(`${path} returned HTTP ${response.status}`);
  return response.json();
}

const number = (value, digits = 0) =>
  value.toLocaleString('en-US', { minimumFractionDigits: digits, maximumFractionDigits: digits });

/* Replay */

function createLane(id, name) {
  const lane = $(id);
  const holders = element('b');
  const detail = element('small');
  const count = element('p', { className: 'count' });
  const servers = element('div', { className: 'servers' });
  lane.append(
    element('h3', {}, element('i', { className: `key ${id}` }), element('span', { id: `${id}-name`, textContent: name })),
    element('div', { className: 'seat' }, holders, detail), servers, count);
  let students = [];
  let rush;

  return {
    show(next) {
      rush = next;
      students = [];
      servers.replaceChildren(...['one', 'two'].map(instance => {
        const list = element('ul', { className: 'students' });
        list.setAttribute('aria-hidden', 'true');
        for (const request of rush.requests.filter(r => r.instance === instance)) {
          const cell = element('li', { className: 's waiting' });
          cell.title = `Student ${request.student}: ${request.status === 201 ? 'enrolled' : 'course full'} after ${number(request.answeredMs, 1)} ms`;
          list.append(cell);
          students.push({ request, cell });
        }
        return element('div', {}, element('p', { textContent: `Server ${instance}` }), list);
      }));
    },
    draw(ms) {
      let lost = 0;
      const won = [];
      for (const { request, cell } of students) {
        const answered = request.answeredMs <= ms;
        const accepted = request.status === 201;
        cell.className = `s ${!answered ? 'waiting' : accepted ? 'won' : 'lost'}`;
        if (answered && accepted) won.push(request);
        if (answered && !accepted) lost++;
      }
      won.sort((a, b) => a.answeredMs - b.answeredMs);
      holders.textContent = won.length === 0 ? 'Seat is free' : `${won.length} ${won.length === 1 ? 'student' : 'students'}, 1 seat`;
      detail.textContent = won.length === 0 ? 'No student has been told they are enrolled yet.'
        : `Enrolled: ${won.length === 1 ? 'student' : 'students'} ${won.map(r => r.student).join(', ')}`;
      const waiting = students.length - won.length - lost;
      count.textContent = waiting > 0 ? `${lost} turned away, ${waiting} waiting`
        : `${lost} turned away. All answers arrived within ${number(Math.max(...rush.requests.map(r => r.answeredMs)), 1)} ms.`;
    },
  };
}

function startReplay(recording) {
  const lanes = { unsafe: createLane('unsafe', 'Unsafe: check, then insert'), safe: createLane('safe', 'SeatLatch: row lock') };
  const play = $('play'), time = $('time'), clock = $('clock'), round = $('round');
  let duration = 0, now = 0, frame = 0, last = 0;

  recording.unsafe.forEach((rush, index) => round.append(element('option', { value: index, textContent: rush.round })));

  function draw() {
    lanes.unsafe.draw(now);
    lanes.safe.draw(now);
    time.value = Math.round(now / duration * 1000);
    time.setAttribute('aria-valuetext', `${number(now, 1)} milliseconds`);
    clock.textContent = `${number(now, 1)} ms`;
    play.textContent = frame ? 'Pause' : now >= duration ? 'Replay' : 'Play';
  }
  function stop() {
    cancelAnimationFrame(frame);
    frame = 0;
  }
  function tick(timestamp) {
    // Browsers pause animation in background tabs. The cap resumes the replay instead of skipping ahead.
    const elapsed = Math.min(Math.max(timestamp - last, 0), 100);
    now = Math.min(duration, now + elapsed / 1000 * duration / REPLAY_SECONDS);
    last = timestamp;
    frame = now < duration ? requestAnimationFrame(tick) : 0;
    draw();
  }
  function start() {
    if (now >= duration) now = 0;
    last = performance.now();
    frame = requestAnimationFrame(tick);
    draw();
  }
  function select(index) {
    stop();
    const rushes = [recording.unsafe[index], recording.safe[index]];
    duration = Math.ceil(Math.max(...rushes.flatMap(rush => rush.requests.map(r => r.answeredMs))));
    lanes.unsafe.show(rushes[0]);
    lanes.safe.show(rushes[1]);
    now = 0;
  }

  play.addEventListener('click', () => { if (frame) { stop(); draw(); } else start(); });
  time.addEventListener('input', () => { stop(); now = time.value / 1000 * duration; draw(); });
  round.addEventListener('change', () => { select(Number(round.value)); start(); });

  const date = new Date(recording.recordedAt).toLocaleDateString('en-US', { dateStyle: 'long', timeZone: 'UTC' });
  $('provenance').textContent = `This is a slowed-down replay, not a live system. It shows the measured timing of all 200 requests in each round, recorded on ${date} (UTC) on one computer (${recording.machine}). It is a separate, shorter run from the benchmark below.`;

  select(0);
  if (matchMedia('(prefers-reduced-motion: reduce)').matches) {
    now = duration;
    draw();
  } else {
    start();
  }
}

/* Results */

function showResults({ setup, unsafe, safe }) {
  $('results-intro').textContent = `The published benchmark sent ${setup.students} requests at once for ${setup.capacity} seat, split across ${setup.instances} application processes, for ${setup.measuredRounds} rounds per version.`;
  const ms = value => `${number(value, 1)} ms`;
  const rows = [
    ['Rounds that double-booked the seat', s => `${s.oversoldRounds} of ${setup.measuredRounds}`],
    ['Most students given the same seat', s => s.maxEnrollmentsPerRound],
    ['Latency, p50', s => ms(s.latencyMs.p50)],
    ['Latency, p95', s => ms(s.latencyMs.p95)],
    ['Latency, p99', s => ms(s.latencyMs.p99)],
    ['Median throughput', s => `${number(s.medianThroughputPerSecond)} requests/s`],
  ];
  const heading = (key, text) => element('th', { scope: 'col' }, element('i', { className: `key ${key}` }), text);
  $('results-table').append(
    element('thead', {}, element('tr', {}, element('th', { scope: 'col', textContent: 'Measure' }), heading('unsafe', 'Unsafe'), heading('safe', 'SeatLatch'))),
    element('tbody', {}, ...rows.map(([label, value]) => element('tr', {},
      element('th', { scope: 'row', textContent: label }),
      element('td', { textContent: value(unsafe) }), element('td', { textContent: value(safe) })))));
}

/* API */

function showEndpoints(api) {
  const resolve = schema => schema?.$ref ? api.components.schemas[schema.$ref.split('/').pop()] : schema;
  const typeOf = schema => {
    if (schema?.type === 'array') return `list of ${schema.items?.$ref ? schema.items.$ref.split('/').pop() : typeOf(schema.items)}`;
    const limits = [
      schema?.minimum !== undefined && `min ${number(schema.minimum)}`,
      schema?.maximum !== undefined && `max ${number(schema.maximum)}`,
      schema?.maxLength !== undefined && `up to ${number(schema.maxLength)} characters`,
      schema?.default !== undefined && `default ${schema.default}`,
    ].filter(Boolean);
    return [schema?.format === 'date-time' ? 'date and time' : schema?.type, ...limits].join(', ');
  };
  const list = (title, items) => items.length === 0 ? [] : [element('div', {}, element('h4', { textContent: title }),
    element('ul', {}, ...items.map(([name, text]) => element('li', {}, element('code', { textContent: name }), ` ${text}`))))];

  for (const [path, methods] of Object.entries(api.paths).sort(([a], [b]) => a.localeCompare(b))) {
    for (const [method, operation] of Object.entries(methods)) {
      const body = resolve(operation.requestBody?.content?.['application/json']?.schema);
      const detail = element('div', { className: 'detail' },
        ...(operation.description ? [element('p', { textContent: operation.description })] : []),
        ...list('Parameters', (operation.parameters ?? []).map(p => [p.name, `(${p.in}) ${typeOf(p.schema)}${p.description ? `. ${p.description}` : ''}`])),
        ...list('JSON body', Object.entries(body?.properties ?? {}).map(([name, schema]) => [name, typeOf(schema)])),
        ...list('Responses', Object.entries(operation.responses).map(([status, r]) => [status, r.description])));
      $('endpoints').append(element('details', {}, element('summary', {},
        element('span', { className: 'method', textContent: method.toUpperCase() }),
        element('code', { className: 'path', textContent: path }),
        element('span', { className: 'about', textContent: operation.summary ?? '' })), detail));
    }
  }
}

function section(file, show, messageId, link) {
  load(file).then(show).catch(error => {
    console.error(error);
    $(messageId).replaceChildren('This part of the page could not be loaded. ',
      element('a', { href: `https://github.com/Spartan2516/SeatLatch${link}`, textContent: 'See it on GitHub' }), '.');
  });
}

section('recording.json', startReplay, 'provenance', '#results');
section('benchmark.json', showResults, 'results-intro', '#results');
section('openapi.json', showEndpoints, 'endpoints', '/blob/main/docs/API.md');
