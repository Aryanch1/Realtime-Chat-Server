# Realtime Chat Server

A realtime chat server built with Java 17 and Spring Boot. Clients connect
over a plain JSON WebSocket protocol, join named rooms, see who is present,
watch typing indicators, and receive recent history the moment they join.
A small REST API covers health, room listing and creation, presence, and
history reads, and a dependency free web client is served at the root so
the server can be tried in a browser with no extra setup.

Copyright (c) 2026 Aryanmouli Cherupalli. MIT License, see [LICENSE](LICENSE).

## Features

- **Rooms** created on first join or ahead of time through the REST API.
  A session belongs to one room at a time; joining another room leaves the
  previous one cleanly.
- **Presence** tracked per room and broadcast on every join, leave, and
  disconnect, with join and leave system notices.
- **Typing indicators** relayed to everyone else in the room.
- **Message history** kept in memory per room with a configurable cap
  (default 100, oldest dropped first). Late joiners get the most recent
  50 messages in their welcome frame.
- **Input validation** on usernames, room names (normalized to lowercase
  slugs), and message text (length, blank, and control character checks).
- **Per-session rate limiting** with a sliding window (default 20 messages
  per 10 seconds), so one flooding client cannot drown a room.
- **REST endpoints** for health, rooms, presence, and history.
- **Static web client** in vanilla HTML, CSS, and JavaScript, no build step.

## Architecture

```
src/main/java/com/aryanmouli/realtimechat/
  RealtimeChatApplication.java     Spring Boot entry point
  config/WebSocketConfig.java      registers the handler at /ws/chat
  websocket/ChatWebSocketHandler   JSON protocol: join, message, typing,
                                   leave, ping; broadcasts and presence
  service/ChatRoomService          in-memory rooms, presence, capped history
  service/RateLimiter              sliding-window limit per session
  service/ChatValidator            username, room, and message validation
  controller/ChatController        REST API under /api
  model/ChatMessage, RoomInfo      immutable records
src/main/resources/
  application.properties           port, history cap, rate limit settings
  static/index.html                browser client
```

State lives in memory in `ChatRoomService`: a concurrent map of rooms,
each with its member sessions and a bounded history deque. Per-room
operations synchronize on the room, so join, leave, append, and snapshot
stay atomic relative to each other. Rooms persist for the life of the
process so history survives everyone leaving; swapping the service for a
database or Redis backed implementation is the natural next step for a
multi-instance deployment.

## WebSocket protocol

Connect to `ws://localhost:8080/ws/chat`. One JSON object per text frame.

Client to server:

| Frame | Fields | Meaning |
|---|---|---|
| `{"type":"join","room":"general","username":"Aryan"}` | room, username | Join (or switch to) a room |
| `{"type":"message","content":"hello"}` | content | Send a message to the current room |
| `{"type":"typing","typing":true}` | typing | Typing indicator on or off |
| `{"type":"leave"}` | | Leave the current room |
| `{"type":"ping"}` | | Answered with `pong` |

Server to client:

| Frame | Fields | Meaning |
|---|---|---|
| `welcome` | room, username, presence, history | Sent to the joiner, with recent history |
| `message` | id, room, username, content, timestamp | A chat message, echoed to the sender too |
| `presence` | room, presence | Full sorted member list after any change |
| `typing` | room, username, typing | Someone else started or stopped typing |
| `system` | room, content | Join and leave notices |
| `left` | room | Acknowledges your leave |
| `error` | error | Validation, protocol, or rate limit problem |
| `pong` | | Reply to `ping` |

Example session:

```json
>> {"type":"join","room":"general","username":"Aryan"}
<< {"type":"welcome","room":"general","username":"Aryan","presence":["Aryan"],"history":[]}
>> {"type":"message","content":"hello room"}
<< {"type":"message","id":"...","room":"general","username":"Aryan","content":"hello room","timestamp":"2026-12-22T14:30:00Z"}
```

## REST API

| Endpoint | Description |
|---|---|
| `GET /api/health` | `{"status":"UP","rooms":n,"timestamp":...}` |
| `GET /api/rooms` | All rooms with member counts, members, history sizes |
| `POST /api/rooms` `{"name":"announcements"}` | Create a room (201 new, 200 if it existed) |
| `GET /api/rooms/{room}` | One room's info, 404 if unknown |
| `GET /api/rooms/{room}/history?limit=50` | Recent messages, oldest first |

Room names in URLs are normalized the same way as in the protocol, so
`GET /api/rooms/General` and `GET /api/rooms/general` are the same room.

## Run it

Requires Java 17 or newer and Maven.

```bash
mvn spring-boot:run
# or build the jar:
mvn package
java -jar target/realtime-chat-server-1.0.0.jar
```

Then open <http://localhost:8080> in two browser windows, pick names, join
the same room, and chat. Settings in `application.properties`:

```properties
server.port=8080
chat.history-cap=100
chat.rate-limit.max-messages=20
chat.rate-limit.window-seconds=10
```

## Tests

```bash
mvn test
```

33 tests: unit tests for the room service (presence, history cap and
ordering, room isolation), the sliding-window rate limiter, and input
validation; MockMvc tests for the REST API; and protocol integration
tests that wire the real handler, room service, and rate limiter together
and drive two clients through join, presence, typing, messaging, history
on late join, room isolation, room switching, validation errors, and
rate limiting.

Real output from the build that produced this README:

```
Tests run: 6, Failures: 0, Errors: 0, Skipped: 0 -- in com.aryanmouli.realtimechat.controller.ChatControllerTest
Tests run: 9, Failures: 0, Errors: 0, Skipped: 0 -- in com.aryanmouli.realtimechat.service.ChatRoomServiceTest
Tests run: 6, Failures: 0, Errors: 0, Skipped: 0 -- in com.aryanmouli.realtimechat.service.ChatValidatorTest
Tests run: 5, Failures: 0, Errors: 0, Skipped: 0 -- in com.aryanmouli.realtimechat.service.RateLimiterTest
Tests run: 7, Failures: 0, Errors: 0, Skipped: 0 -- in com.aryanmouli.realtimechat.websocket.ChatWebSocketIntegrationTest
Tests run: 33, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

## Tech stack

Java 17, Spring Boot 3.3.5 (Spring Web, Spring WebSocket, Bean
Validation), Jackson for the JSON protocol, JUnit 5 and Mockito for
tests. No database and no external services; everything runs in one JVM.

## License

MIT License. Copyright (c) 2026 Aryanmouli Cherupalli.
