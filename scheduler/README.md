# Scheduler & Process Management (`scheduler/`)

**Status:** `Planned`

This directory will contain task scheduling, context switching, threads, and process isolation logic for JavaOS.

## Purpose

Enable concurrent execution of kernel tasks, hardware interrupt deferred work, OS services, and user-space or managed JVM-X workloads.

## Planned Responsibilities (Phase 8)

- Kernel task/thread representation and execution state preservation.
- Low-level x86_64 context switching routines (generated via J-AOT).
- Preemptive timer-driven scheduler (starting with a simple round-robin policy).
- Synchronization primitives (spinlocks, mutexes, wait queues).
- Basic process abstraction and address-space switching.

## Dependencies

- `kernel/` (timer interrupts, TSS, interrupt return path)
- `memory/` (per-task stacks and address spaces)
- `runtime/` (coordination with JVM-X threads and safepoints)

## Note

This directory is currently documentation-only and is not yet registered as a Maven module. No scheduler code exists yet.

## Related Documentation

- [Architecture](../docs/ARCHITECTURE.md)
- [Roadmap](../docs/ROADMAP.md)
