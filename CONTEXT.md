# Handoff / Context — Java Task Scheduler (LLD Interview Preparation)

*Last updated: 2026-12-24. Stage 1 complete. Read this file at the start of a new session to catch up.*

---

## 1. Goal & Role

- User is preparing for **Senior SWE LLD interviews** (Google, Amazon, Microsoft, Flipkart, Uber) and wants to independently design and implement medium-to-hard LLD problems in Java.
- Project: **Task Scheduler / Job Scheduler**, initially **single-instance, in-memory, pure Java**; distributed version is a **future phase** (do not jump into it yet).
- **Current interaction mode (user changed it explicitly):** "First we can build the full application. You act as my helper. Lets discuss." → Build it together incrementally, discuss decisions before coding, explain in **simple English**, no giant code dumps, no Socratic interview grilling anymore (but still ask for confirmation on design choices).
- User has ~7 years Java/Spring Boot backend experience; do **not** assume LLD concepts are mastered. Explain: problem first → why → simple example → small code.

## 2. Environment & Project Location

- Working directory: `D:\JobScheduler` (Git repo on `main`, **no commits yet**).
- Only **JDK 17** installed (`C:\Program Files\Java\jdk-17`); `java -version` = 17.0.10.
- **IntelliJ IDEA 2025.3.1** installed; project SDK now **JDK 17**.
- Gradle wrapper **9.0.0**, `settings.gradle` = `rootProject.name = 'JobScheduler'`.
- `build.gradle`: `java` + `application` plugins, `group = 'com.jobscheduler'`, `mainClass = 'com.jobscheduler.Main'`, Java 17 toolchain, JUnit 5 (`junit-bom:5.14.5`, `junit-jupiter`, `junit-platform-launcher`), `useJUnitPlatform()`. Mockito to be added in Stage 8.
- Root `.gitignore`: `.gradle/`, `build/`, `out/`, `.idea/workspace.xml`, `.idea/shelf/`.
- No Spring Boot, DB, Redis, Kafka, Maven, or external infrastructure in Phase 1.

## 3. Requirements

**Functional:** submit task, schedule at future time, recurring at fixed intervals, priority, cancellation, status tracking, automatic retry, concurrent execution, task history (attempts/results).

**Statuses:** `SCHEDULED`, `QUEUED`, `RUNNING`, `COMPLETED`, `FAILED`, `CANCELLED`.

**Technical:** thread-safe management, multiple workers, priority-based execution, pluggable retry policies, extensible task types, proper exception handling, low coupling, testable.

**Tech stack:** Java 17+, Gradle, IntelliJ, `ExecutorService`, `PriorityBlockingQueue`, in-memory collections, JUnit 5 + Mockito.

**SOLID:** SRP (separate scheduling/execution/retry/persistence), OCP (new task types without touching scheduler), LSP, ISP (focused interfaces), DIP (depend on abstractions).

**Patterns (introduce only when justified, explain the problem each solves):** Strategy (retry, prioritisation), Factory (task types), Observer (status notifications), Command (encapsulated tasks), Singleton (only if justified), Dependency Injection (workers/policies/repositories).

**Roadmap:**
1. ✅ Basic task submission and execution — **DONE**
2. ⬜ Delayed and recurring scheduling — **NEXT**
3. ⬜ Priority-based task queue
4. ⬜ Multiple worker threads
5. ⬜ Cancellation and status tracking
6. ⬜ Retry policies + exponential backoff
7. ⬜ Extensible task types and design patterns
8. ⬜ Unit testing and edge cases

**Challenges to address later:** simultaneous readiness, concurrency, priority among eligible tasks, race conditions, cancel while waiting vs while running, retry delay calculation, duplicate execution, worker exceptions, recurring task correctness, testing concurrency (use `CountDownLatch`/`AtomicReference`, never `Thread.sleep()`).

## 4. Decisions Made

| Topic | Decision & rationale |
|---|---|
| Root package | `com.jobscheduler`. Target layout as we grow: `api/` (interfaces), `model/` (`TaskStatus`, `TaskMetadata`, `TaskAttempt`), `core/` (engine/concurrency), `task/` (concrete work + `TaskFactory`), `retry/`, `listener/`, `Main` at root. Add packages progressively, not upfront. Avoid `util`/`manager`/`service`. |
| Stage 1 scope | Submit task, run asynchronously on one background thread, clean shutdown. No delays, priority, workers, cancellation, retries, status yet. |
| `submit` semantics | Fire-and-forget / non-blocking, so checkout doesn't wait for e.g. email delivery. |
| Interface naming | `TaskScheduler.submitTask(Task)` (user's choice). |
| `Task` | `@FunctionalInterface` with `void execute() throws Exception;` + `default String id()` returning `getClass().getSimpleName()` (override for custom ids). Checked `Exception` lets real tasks throw `IOException` etc. |
| `TaskScheduler` | `extends AutoCloseable` with `submitTask(Task)` and `close()` overriding **without** `throws Exception` (try-with-resources, no forced catch). |
| Executor call | `executorService.execute(() -> runSafely(task))`, **NOT** `executorService.submit(...)`. `submit()` hides exceptions inside the returned `Future` (which we discard) → silent task loss; `submit(task::execute)` also doesn't compile because `Task.execute()` declares `throws Exception` and `Runnable.run()` can't. |
| `runSafely(Task)` | Private boundary/translator between `Task` (checked exceptions allowed) and `Runnable` (no checked exceptions); catches `Exception` (not `Throwable`), logs with stack trace + `task.id()`; marks caller-thread vs worker-thread boundary; future hook for status updates, retries, listeners, `TaskAttempt`. |
| Lifecycle | `AtomicBoolean closed`, `compareAndSet(false, true)` for idempotent `close()`, `shutdown()` → `awaitTermination(5, SECONDS)` → `shutdownNow()`, restore interrupt flag with `Thread.currentThread().interrupt()`. |
| Concurrency guard | `closed.get()` check + catch `RejectedExecutionException` to handle the check-then-act race with `close()` and present one consistent `IllegalStateException` to callers. |
| Null handling | `Objects.requireNonNull(...)` at public boundaries (constructor + `submitTask`) → fail fast on caller's thread with clear message. |
| DI | Public `InMemoryTaskScheduler(ExecutorService)` constructor injection for testability; no framework. |

## 5. Current Code (Stage 1, all in `src/main/java/com/jobscheduler/`)

- `Task.java` — `@FunctionalInterface`, `execute() throws Exception`, `default String id()`.
- `TaskScheduler.java` — `extends AutoCloseable`, `submitTask(Task)`, `close()`.
- `InMemoryTaskScheduler.java` — `ExecutorService` (single thread default), `AtomicBoolean closed`, `Objects.requireNonNull` guards, `@Override submitTask` with `RejectedExecutionException` → `IllegalStateException`, `runSafely` logging via `logger.log(Level.SEVERE, "Task execution failed: " + task.id(), e)`, idempotent `close()` with timeout + interrupt restore.
- `Main.java` — try-with-resources demo submitting 4 tasks (lambda, named id, one deliberately failing, one after failure) and printing that the caller wasn't blocked.

`src/test/java/com/jobscheduler/InMemoryTaskSchedulerTest.java` — 6 JUnit 5 tests using `CountDownLatch` / `AtomicReference` / `CompletableFuture` (no sleeps):
`submittedTaskRunsOnBackgroundThread`, `closeWaitsForRunningTaskToFinish`, `submitAfterCloseThrowsIllegalStateException`, `failedTaskDoesNotKillWorker`, `nullTaskIsRejectedImmediately`, `closeIsIdempotent`.

**Verification:** `.\gradlew.bat test run` → BUILD SUCCESSFUL; all 6 tests pass; demo shows `Main finished submitting; caller was not blocked.` before worker output, failed task logged with stack trace, and worker surviving.

## 6. Next Step (Stage 2 — Delayed and Recurring Scheduling)

Discuss before coding:
- How to represent "run at `Instant`" and "every `Duration`" without changing `Task` into a god interface (candidate: `ScheduledTask` metadata / `TaskMetadata` in `model/`, or a `schedule(Task, Instant)` / `scheduleAtFixedRate(Task, Duration)` API on `TaskScheduler`).
- `ScheduledThreadPoolExecutor` vs `DelayQueue` + our own dispatcher loop: which gives us control over priority (Stage 3), cancellation (Stage 5), and recurring retries (Stage 6)?
- Where to put the `api/` and `model/` packages and refactor `Task`/`TaskScheduler`/`RetryPolicy` into them.
- Review the pending engineering questions: cancelled task still in delay queue, recurring task overlapping executions, missed runs, shutdown with pending delayed tasks.

## 7. Concepts Already Explained (don't re-teach from scratch)

- `Objects.requireNonNull(obj, msg)` = JDK null guard returning the value or throwing `NullPointerException(msg)`; fail-fast at boundary.
- Why `runSafely` is separate = separates caller-side admission from worker-side execution, marks thread boundary, future hook for retries/status/history (restaurant front-desk vs kitchen analogy).
- Why `submit(task::execute)` is wrong = doesn't compile (`incompatible thrown types java.lang.Exception`), and even if fixed, `submit()` swallows failures into the discarded `Future`.
- Why `RejectedExecutionException` is caught = check-then-act race with `close()` shutting down the executor between `closed.get()` and `execute()`.

## 8. Housekeeping

- A duplicate copy of this document lives at `C:\Users\Manoj\.opencode\plan\JobScheduler-LLD-Context.md`; this one (`D:\JobScheduler\CONTEXT.md`) is the project copy to keep updated.
- Keep responses in **simple English**, practical, step-by-step, discussing decisions before writing code.
