# Contributing

Bug reports, questions and pull requests are welcome. For a larger change, please open an issue first so we can agree on the approach.

## Set up

You need JDK 21. The Maven wrapper downloads Maven, and the tests start their own temporary PostgreSQL server, so nothing else has to be installed.

```sh
./mvnw verify
```

On Windows, use `mvnw.cmd verify`. Do not run the build as root on Linux, because PostgreSQL refuses to start as root.

## Where things live

| Path | Contents |
| --- | --- |
| `app` | The deployable API |
| `app/src/main/resources/db/migration` | Flyway migrations |
| `benchmark` | Load generator, report writer and the deliberately unsafe comparison |
| `site` | The demo site. It replays `recording.json`, which the benchmark writes next to its report |
| `docs` | API reference, design notes and published results |

## Guidelines

- Keep `EnrollmentService.enroll` short. It holds a row lock, so any extra work slows every other student in the queue.
- Take locks in the existing order: idempotency key first, then course.
- Test changes to locking, transactions or constraints against PostgreSQL. A mock cannot show a race.
- Keep unsafe code inside `benchmark`. The `app` module must never depend on it.
- Add a new migration instead of editing one that has been released.
- Never edit `site/recording.json` or files in `docs/results` by hand. Run the benchmark and copy its output.

By contributing, you agree that your work is released under the [MIT license](LICENSE).
