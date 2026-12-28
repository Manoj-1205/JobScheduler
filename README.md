# JobScheduler

A Java Task Scheduler built from scratch as a Low-Level Design (LLD) practice project.

The goal is to learn practical object-oriented design, SOLID principles, design patterns, and Java concurrency by building a working scheduler step by step — starting with a single-instance, in-memory implementation before evolving it into a distributed one.

## Tech Stack

- Java 17
- Gradle
- JUnit 5 (tests)
- IntelliJ IDEA

No Spring Boot, database, Redis, Kafka, or other external infrastructure in the initial phase.

## Build & Run

```bash
.\gradlew.bat build   # compile and package
.\gradlew.bat run     # run the demo (com.jobscheduler.Main)
.\gradlew.bat test    # run JUnit 5 tests
```
 
## Status

Work in progress — built incrementally, one concept at a time. See `CONTEXT.md` for the full design notes, decisions, and roadmap.
