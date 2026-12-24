# API reference

The base path is `/api/v1`, and requests and responses use JSON. A running instance serves interactive documentation at `/swagger-ui.html` and the OpenAPI description at `/v3/api-docs`. A copy is saved in [openapi.json](openapi.json).

Every response has an `X-SeatLatch-Instance` header that names the application instance that handled it.

## Endpoints

| Method and path | Purpose | Success |
| --- | --- | --- |
| `POST /courses` | Create a course | `201` |
| `GET /courses` | List courses | `200` |
| `GET /courses/{courseId}` | Get a course | `200` |
| `GET /courses/{courseId}/availability` | Get seat availability | `200` |
| `POST /students` | Register a student | `201` |
| `GET /students/{studentId}` | Get a student | `200` |
| `POST /courses/{courseId}/enrollments` | Enroll a student | `201`, or `200` for a retry |
| `GET /courses/{courseId}/enrollments` | List a course's enrollments | `200` |
| `DELETE /enrollments/{enrollmentId}` | Cancel an enrollment | `204` |

Lists accept `limit` (1 to 200, default 50) and `offset` (default 0).

## Create a course

```http
POST /api/v1/courses
Content-Type: application/json

{"code": "COP4710", "title": "Database Systems", "capacity": 1}
```

`code` has at most 32 characters and is unique. `title` has at most 200 characters. `capacity` is between 1 and 10,000.

```json
{
  "id": 1,
  "code": "COP4710",
  "title": "Database Systems",
  "capacity": 1,
  "seatsTaken": 0,
  "seatsAvailable": 1,
  "createdAt": "2026-12-24T04:00:00Z"
}
```

## Register a student

```http
POST /api/v1/students
Content-Type: application/json

{"studentNumber": "S1001", "fullName": "Ada Example"}
```

## Enroll a student

```http
POST /api/v1/courses/1/enrollments
Content-Type: application/json
Idempotency-Key: 3f0c8a52-enroll-1

{"studentId": 1}
```

`Idempotency-Key` is required. It has 1 to 128 letters, digits, dots, underscores, colons or hyphens. Generate a new key for each enrollment a student asks for, and send the same key again when you retry.

```json
{"id": 1, "courseId": 1, "studentId": 1, "enrolledAt": "2026-12-24T04:00:05Z"}
```

The `Idempotent-Replayed` header is `true` when the response repeats an earlier success.

## Check availability

```json
{"courseId": 1, "capacity": 1, "seatsTaken": 1, "seatsAvailable": 0, "full": true}
```

Availability is a snapshot. Another student may take the seat before your request arrives, so always handle `COURSE_FULL`.

## Errors

Errors are [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) problem documents with an additional `code`. Use `code` in programs, because the wording of `detail` may change.

```json
{
  "title": "Conflict",
  "status": 409,
  "detail": "Course 1 has no seats available",
  "instance": "/api/v1/courses/1/enrollments",
  "code": "COURSE_FULL"
}
```

| Status | Code | Meaning |
| --- | --- | --- |
| `400` | `VALIDATION_FAILED` | A field or parameter is not valid. `errors` lists the reasons. |
| `400` | `BAD_REQUEST` | The JSON cannot be read, or a required header is missing. |
| `404` | `COURSE_NOT_FOUND`, `STUDENT_NOT_FOUND`, `ENROLLMENT_NOT_FOUND` | The resource does not exist. |
| `409` | `COURSE_FULL` | No seat is available. |
| `409` | `ALREADY_ENROLLED` | The student is already enrolled in the course. |
| `409` | `COURSE_CODE_TAKEN`, `STUDENT_NUMBER_TAKEN` | The value is already in use. |
| `422` | `IDEMPOTENCY_KEY_REUSED` | The key belongs to a different enrollment request. |
| `503` | `TEMPORARILY_UNAVAILABLE` | The database is busy. Wait for `Retry-After`, then retry with the same key. |
| `500` | `INTERNAL_ERROR` | An unexpected failure. Nothing was committed. |
