# Design notes

## The problem

An enrollment has to check that a seat is free and then take it. If two requests both check before either one writes, both see the same free seat. Wrapping the two steps in a transaction does not fix this. PostgreSQL's default isolation level, `READ COMMITTED`, hides uncommitted rows from other transactions, so each request still counts zero enrollments.

A Java lock does not fix it either, because a second application instance has its own memory. The database is the only thing that every instance shares, so the decision has to be made there.

## The enrollment transaction

`EnrollmentService.enroll` runs these statements in one transaction:

1. **Claim the idempotency key** with `INSERT ... ON CONFLICT DO NOTHING`. If the key was already committed, return the stored result.
2. **Lock the course** with `SELECT ... FOR UPDATE`. Every other request for this course waits here, whichever instance it reached.
3. **Check** that the student is not already enrolled and that a seat is free. The lock guarantees that the seat count is current.
4. **Take the seat** by incrementing `courses.seats_taken`.
5. **Insert the enrollment.**
6. **Store the result** with the idempotency key.

The commit makes all of it visible and releases the lock. Any failure undoes all of it.

## What each mechanism protects

| Mechanism | Protects against |
| --- | --- |
| Row lock on the course | Two requests taking the same seat |
| `ck_courses_seats_taken` check constraint | A future bug committing an oversold counter |
| `uq_enrollments_course_student` unique constraint | The same student enrolling twice |
| Foreign keys | Enrollments for missing students or courses |
| Idempotency record | A retry consuming a second seat |
| Transaction | A seat being taken without an enrollment, or the reverse |

The unique constraint alone does not protect capacity. The unsafe version in `benchmark` has one and still oversells, because the extra enrollments belong to different students.

## Idempotency

A client that loses the response cannot tell whether its request succeeded. It can retry with the same `Idempotency-Key`:

- If the first attempt committed, the retry gets the original enrollment with status `200`.
- If the first attempt is still running, the retry waits on the key's unique index and then gets the same answer.
- If the first attempt failed, its key was rolled back with everything else, so the retry runs normally.

Only successes are stored. A student who was told the course is full can therefore retry with the same key and succeed after someone cancels. The stored result is a copy, so a retry that arrives after a cancellation still reports the original enrollment and does not enroll the student again.

## Rollback

The seat counter is incremented before the enrollment is inserted. If the insertion fails, an open transaction holds a wrong count, and the rollback has to repair it. `TransactionIT` covers this in two ways: an unknown student violates a real foreign key, and a trigger installed by the test raises an unexpected error. In both cases the counter returns to zero and no enrollment or key remains.

## Waiting and overload

Requests for a popular course wait in two places, and both waits have a limit.

| Wait | Default limit | Setting |
| --- | --- | --- |
| Free connection from the HikariCP pool | 5 seconds | `SEATLATCH_DB_POOL_TIMEOUT_MS` |
| Row lock (`lock_timeout`) | 5 seconds | `SEATLATCH_LOCK_TIMEOUT_MS` |

When either limit is reached, the client gets `503` with a `Retry-After` header.

Each instance has 10 connections by default. Requests for one course run one at a time, so a larger pool would not speed them up.

## Alternatives considered

| Approach | Why it was not chosen |
| --- | --- |
| `SERIALIZABLE` isolation | Correct, but conflicting transactions fail and need a retry loop. With 100 requests for one row, most attempts would conflict. |
| Version column (optimistic locking) | Has the same problem under heavy contention. It suits data that is rarely contested. |
| One conditional `UPDATE ... WHERE seats_taken < capacity` | Also correct, and it holds the lock for less time. The explicit lock makes it simple to return a precise reason, such as already enrolled or course full. |
| Redis or another distributed lock | Adds a second system that can disagree with the database. |

## Limits

- Enrollments for one course are processed one at a time. Different courses do not block each other.
- `idempotency_records` grows until old rows are deleted. The project does not include a cleanup job.
- There is no waiting list, authentication or rate limiting.
