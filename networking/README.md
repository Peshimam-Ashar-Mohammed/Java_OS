# Networking (`networking/`)

**Status:** `Planned`

This directory will contain the networking stack and network device driver interfaces for JavaOS.

## Purpose

Enable JavaOS to communicate over standard network protocols in QEMU and eventually on real hardware, implemented in Java without relying on an external C TCP/IP stack.

## Planned Responsibilities (Phase 11)

- Network interface abstraction (packet RX/TX buffers).
- Initial QEMU-friendly NIC driver (e.g., VirtIO-net or e1000).
- Core protocol layers: Ethernet, ARP, IPv4, ICMP (ping), UDP.
- Minimal TCP state machine and socket-style API for JavaOS services.

## Dependencies

- `drivers/` (PCI enumeration and NIC driver)
- `memory/` (packet buffer management)
- `scheduler/` (asynchronous RX/TX handling and blocking sockets)

## Note

This directory is currently documentation-only and is not yet registered as a Maven module. No networking code exists yet.

## Related Documentation

- [Architecture](../docs/ARCHITECTURE.md)
- [Roadmap](../docs/ROADMAP.md)
