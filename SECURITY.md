# Security policy

## Supported versions

Security fixes go into the latest release.

## Report a vulnerability

Please do not open a public issue. Use [private vulnerability reporting](https://github.com/Spartan2516/SeatLatch/security/advisories/new) and include the affected version, the steps to reproduce the problem and its impact.

## Before you deploy it

SeatLatch demonstrates concurrency control. It has no authentication, authorization or rate limiting, so anyone who can reach the API can enroll or cancel any student. Before exposing it to a network:

- Put it behind a gateway that authenticates callers and checks that a student acts only for themselves.
- Set `SEATLATCH_DB_PASSWORD`. The default in `compose.yaml` is for local use only.
- Set `springdoc.api-docs.enabled=false` and `springdoc.swagger-ui.enabled=false` if the API description should not be public.
- Delete old rows from `idempotency_records` on a schedule that is longer than your clients keep retrying.

Compose publishes the two API ports on `127.0.0.1` only and does not publish the database port.
