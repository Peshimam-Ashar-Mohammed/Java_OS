# Development and verification

This repository is a Java-first x86_64 OS project. The Windows workflow uses JDK 21+, Maven 3.9+, PowerShell, native QEMU, and OVMF. Check availability with `scripts/check-environment.ps1`.

## Build

```powershell
mvn clean test        # host-side unit tests
mvn clean package     # compile, test, package six Maven modules
.\scripts\build-kernel.ps1
```

The kernel script invokes J-AOT to produce `build\kernel.elf`, validates/stages the Limine ESP through J-Tools, and writes `build\esp`. `-SkipMaven` is useful only when module classes are already built.

## Run and verify

```powershell
.\scripts\run-qemu.ps1                         # graphical QEMU, serial log to build\serial.log
.\scripts\run-qemu.ps1 -Headless -InteractiveSerial # interactive serial terminal
.\scripts\run-qemu.ps1 -DebugGdb               # QEMU paused with GDB stub on port 1234
.\scripts\boot-smoke-test.ps1                  # separate headless QEMU input/boot test
```

Interactive serial mode attaches QEMU COM1 to the terminal for both input and output. Use `Ctrl+C` to close QEMU. The debug flow also requires GDB and the VS Code C/C++ debug extension. Host tests and image validation do not establish that interrupts, scheduling, keyboard, IPC, or shell input work in a fresh boot.

## VS Code tasks

Use **Terminal → Run Task...**:

- `ZenJavaOS: Build`
- `ZenJavaOS: Run`
- `ZenJavaOS: Run Interactive`
- `ZenJavaOS: Test`
- `ZenJavaOS: Debug`
- `ZenJavaOS: Clean`
- `ZenJavaOS: Build Release Image`
- `ZenJavaOS: Boot Smoke Test`

The Run tasks build first. `Build Release Image` stages a checksummed kernel ELF and EFI System Partition directory under ignored `build\release`; it does not create a raw disk or ISO.

## Audited host limitation

At the 2026-12-31 audit, Java 21.0.11, Maven 3.9.11, native Windows QEMU 11.2.0, and OVMF were available. QEMU is installed at `C:\Program Files\qemu` but not on PATH. The QEMU smoke test passed through UEFI/Limine and exercised PS/2 commands; `ZenJavaOS: Run Interactive` is currently open at the shell prompt.

## Related

- [Technical audit](TECHNICAL_AUDIT.md)
- [Product roadmap](ROADMAP.md)
- [Boot process](BOOT_PROCESS.md)
