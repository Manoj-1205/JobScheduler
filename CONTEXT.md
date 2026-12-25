# Handoff / Context — Java Task Scheduler (LLD Interview Preparation)

*Last updated: 2026-12-25. Stage 1 complete; Stage 2 in progress (design + review done, corrected code given in chat but NOT yet applied to disk).*

> Note: this is the **plan-folder copy** updated while in Plan mode. The project copy `D:\JobScheduler\CONTEXT.md` is still the Stage-1 version and must be synced once out of Plan mode.

---

## 1. Goal & Role

- User is preparing for **Senior SWE LLD interviews** (Google, Amazon, Microsoft, Flipkart, Uber) and wants to independently design and implement medium-to-hard LLD problems in Java.
- Project: **Task Scheduler / Job Scheduler**, initially **single-instance, in-memory, pure Java**; distributed version is a **future phase** (do not jump into it yet).
- **Interaction mode:** "First we can build the full application. You act as my helper. Lets discuss." → Build together incrementally, **step by step**, discuss decisions before coding, **do not dump a full solution or large code unless explicitly asked**, simple English, problem first → why → small example → small code. Ask for confirmation on design choices. No Socratic interview grilling anymore.
- User has ~7 years Java/Spring Boot backend experience; do **not** assume LLD concepts are mastered.

## 2. Environment & Project Location

- Working directory: `D:\JobScheduler` (Git repo on `main`, **no commits yet**).
- Only **JDK 17** installed (`C:\Program Files\Java\jdk-17`); `java -version` = 17.0.10.
- **IntelliJ IDEA 2025.3.1** installed; project SDK now **JDK 17**.
- Gradle wrapper **9.0.0**, `settings.gradle` = `rootProject.name = 'JobScheduler'`.
- `build.gradle`: `java` + `application` plugins, `group = 'com.jobscheduler'`, `mainClass = 'com.jobscheduler.Main'`, Java 17 toolchain, JUnit 5 (`junit-bom:5.14.5`, `junit-jupiter`, `junit-platform-launcher`), `useJUnitPlatform()`. Mockito later in Stage 8.
- Root `.gitignore`: `.gradle/`, `build/`, `out/`, `.idea/workspace.xml`, `.idea/shelf/`.
- No Spring Boot, DB, Redis, Kafka, Maven, or external infrastructure in Phase 1.

## 3. Requirements & Roadmap

**Functional:** submit task, schedule at future time, recurring at fixed intervals, priority, cancellation, status tracking, automatic retry, concurrent execution, task history (attempts/results).
**Statuses:** `SCHEDULED`, `QUEUED`, `RUNNING`, `COMPLETED`, `FAILED`, `CANCELLED`.
**Technical:** thread-safe management, multiple workers, priority-based execution, pluggable retry policies, extensible task types, proper exception handling, low coupling, testable.
**SOLID:** SRP, OCP, LSP, ISP, DIP. **Patterns (only when justified):** Strategy, Factory, Observer, Command, Singleton (only if justified), DI.

1. ✅ Basic task submission and execution — **DONE** (`.\gradlew.bat test run` passes, 6 JUnit 5 tests)
2. ⬜ Delayed and recurring scheduling — **IN PROGRESS**
3. ⬜ Priority-based task queue
4. ⬜ Multiple worker threads
5. ⬜ Cancellation and status tracking
6. ⬜ Retry policies + exponential backoff
7. ⬜ Extensible task types and design patterns
8. ⬜ Unit testing and edge cases

**Later challenges:** simultaneous readiness, priority among eligible tasks, race conditions, cancel while waiting vs running, retry delays, duplicate execution, worker exceptions, recurring overlap, concurrency tests with `CountDownLatch`/`AtomicReference` (never `Thread.sleep()`).

## 4. Decisions Made

| Topic | Decision & rationale |
|---|---|
| Root package | `com.jobscheduler`, flat for now. Later: `api/`, `model/`, `core/`, `task/`, `retry/`, `listener/`, `Main` at root. Add packages progressively; avoid `util`/`manager`/`service`. |
| Stage 1 | Submit task → run async on single worker thread → clean shutdown. `submitTask` fire-and-forget, unchanged in Stage 2. |
| `Task` | `@FunctionalInterface`, `void execute() throws Exception;`, `default String id()` = `getClass().getSimpleName()`. |
| `TaskScheduler` | `extends AutoCloseable`, `submitTask(Task)`, `close()` without `throws Exception`. |
| Executor call | `executorService.execute(() -> runSafely(task))`, **NOT** `submit(...)` (which hides exceptions in the discarded `Future`; `submit(task::execute)` also fails to compile due to `throws Exception`). |
| `runSafely(Task)` | Boundary translating checked `Exception` into handled/logged form; future hook for status, retry, listeners, `TaskAttempt`. |
| Lifecycle | `AtomicBoolean closed`, `compareAndSet`, `shutdown()` → `awaitTermination(5s)` → `shutdownNow()`, restore interrupt. |
| Guard | `closed.get()` + catch `RejectedExecutionException` → `IllegalStateException` (check-then-act race with `close()`). |
| Null safety | `Objects.requireNonNull` at public boundaries. |
| DI | Public `InMemoryTaskScheduler(ExecutorService)` constructor. |
| **Stage 2 mechanism** | User chose **Option B: `DelayQueue` + dedicated dispatcher thread** (over `ScheduledThreadPoolExecutor`), because we control the flow for Stages 3–6 (priority, cancellation, retries). |
| **Recurring policy** | User chose **fixed rate** (next run based on original schedule, not task finish time). |
| **Delay time API** | `ScheduleTime` (hour+minute) converted to absolute `Instant` (next occurrence today, else tomorrow) using `ZoneId.systemDefault()`. Recommended `Instant` as the clean core API with `ScheduleTime` as convenience overload; open question whether to keep `ScheduleTime` in the public `TaskScheduler` interface or only at the demo/UI boundary. |
| Dispatcher | Created/started by `InMemoryTaskScheduler` in constructor (`new Thread(this::dispatchLoop, "job-dispatcher")`), one dedicated thread separate from worker pool; stopped via `interrupt()` + `join()` in `close()`. |

## 5. Current Code on Disk (Stage 2 attempt by user — DOES NOT WORK YET)

Files in `src/main/java/com/jobscheduler/`:
- `Task.java` — unchanged Stage 1 interface.
- `TaskScheduler.java` — adds `void scheduleTask(Task task, ScheduleTime runAt);` and `void scheduleRecurringTask(Task task, Duration interval);` (unused `Instant` import).
- `ScheduleTime.java` — `hour`, `minute` ints, non-final, **no validation**.
- `DelayTask.java` — `implements Delayed`, holds `String taskName` + `ScheduleTime delay`; `getDelay` computes `TimeUnit.HOURS.toNanos(hour) + TimeUnit.MINUTES.toNanos(minute) - System.nanoTime()`; `compareTo` casts to `DelayTask` and compares that value; unused `LocalTime` import.
- `InMemoryTaskScheduler.java` — adds `private DelayQueue<DelayTask> delayQueue = new DelayQueue<>();`, `scheduleTask(Task, ScheduleTime)` does `delayQueue.add(new DelayTask(task.id(), runAt));`, `scheduleRecurringTask` is **empty**, `close()` unchanged (does not stop dispatcher). Unused `Instant` import.
- `Main.java` and `src/test/java/com/jobscheduler/InMemoryTaskSchedulerTest.java` — unchanged from Stage 1.

### Review given (3 critical bugs + cleanups)

1. **Clock mismatch:** `System.nanoTime()` is an arbitrary monotonic counter (often time since boot), not nanos since midnight → `getDelay()` is strongly negative → every task is immediately due. Also `hour+minute` is a time-of-day, not an absolute due time; and `getDelay` must `unit.convert(...)`.
2. **`DelayTask` discards the `Task`:** stores only `task.id()` (a String) → nothing to execute when taken from the queue.
3. **No dispatcher thread:** nobody calls `take()`, so scheduled tasks sit forever.
4. `close()` must interrupt + join dispatcher and log dropped pending tasks.
5. Empty `scheduleRecurringTask` = broken contract; defer until implemented.
6. `ScheduleTime`: validate hour 0–23 / minute 0–59, make fields `final`.
7. Make `delayQueue` `final`; remove unused imports; redundant cast in `compareTo`; rename `DelayTask` → `ScheduledTask`.

### Corrected code shared in chat (NOT applied to disk)

- `ScheduleTime` — `final` class, `final` fields, constructor validation, `toString`.
- `ScheduledTask` (replaces `DelayTask`) — package-private `final class implements Delayed` holding `private final Task task` + `private final long runAtMillis = runAt.toEpochMilli()`; `getDelay(unit)` = `unit.convert(runAtMillis - System.currentTimeMillis(), MILLISECONDS)`; `compareTo` compares `runAtMillis`.
- `TaskScheduler` — `submitTask(Task)`, `scheduleTask(Task, Instant)`, `scheduleTask(Task, ScheduleTime)`, `close()` (no `scheduleRecurringTask` yet).
- `InMemoryTaskScheduler` — `final DelayQueue<ScheduledTask> taskQueue`, `final Thread dispatcherThread` started in constructor, `toNextInstant(ScheduleTime)` with `ZonedDateTime` today-else-tomorrow, `scheduleTask(Task, Instant)` with post-offer `closed` guard, `scheduleTask(Task, ScheduleTime)` delegates, `dispatchLoop()` looping `while (!closed.get()) { take() -> executorService.execute(() -> runSafely(...)) }` catching `RejectedExecutionException` on shutdown, `close()` interrupts + joins dispatcher then shuts down executor and warns about pending queued tasks. `submitTask` unchanged so Stage 1 tests keep passing.

## 6. Concepts Already Explained (don't re-teach from scratch)

- `Objects.requireNonNull`, fail-fast at boundaries.
- `runSafely` = boundary/translator between `Task` and `Runnable`, caller-thread vs worker-thread boundary (front desk vs kitchen analogy).
- `ExecutorService.execute()` vs `submit()`; `submit(task::execute)` compile error (`incompatible thrown types java.lang.Exception`).
- `RejectedExecutionException` = check-then-act race with `close()`.
- `DelayQueue` + `Delayed` (`getDelay`, `compareTo` with stable due time), `take()` blocks until due / interrupt (CPU parks thread when waiting), `poll()` non-blocking, thread-safe and unbounded.
- Dispatcher vs worker thread (2-worker example: 3 due tasks → 2 run concurrently, 3rd waits in executor queue; dispatcher stays free). Dispatcher is created by `InMemoryTaskScheduler`, named `"job-dispatcher"`, loop named `dispatchLoop` ("dispatch" = hand off, "Loop" = repeats until shutdown), started with `.start()` (not calling `dispatchLoop()` directly, which would block the constructor).
- `this::dispatchLoop` method reference = `() -> this.dispatchLoop()` = `Runnable`.
- `TimeUnit` enum + `unit.convert(...)` for honoring requested unit.
- Converting `ScheduleTime` (time-of-day) → absolute `Instant` (next occurrence today/tomorrow).
- `private` fields are accessible across *objects of the same class* (`that.runAtMillis`), and `(DelayedMessage) other` cast is needed because `compareTo` takes `Delayed`.

## 7. Next Steps

1. Apply the corrected Stage 2 code (steps 1–4) to disk (switch out of Plan mode first) and sync `D:\JobScheduler\CONTEXT.md`.
2. Add a `Main` demo for delayed tasks + JUnit 5 tests with short delays using `CountDownLatch` (no `Thread.sleep()` in assertions).
3. **Step 5:** implement `scheduleRecurringTask(Task, Duration)` with **fixed rate**: after each run, re-add `ScheduledTask` with `runAt = previousRunAt.plus(interval)` (decide where to handle overlapping runs / missed runs).
4. Then Stage 3: priority ordering among eligible tasks.

## 8. Housekeeping

- Duplicate context doc exists inside the project at `D:\JobScheduler\CONTEXT.md` (currently stale — Stage 1 version). Sync it with this file as soon as we are out of Plan mode.
- Keep responses in **simple English**, step-by-step, discussing design before writing code.
