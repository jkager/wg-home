# Endpoint verification log

## 2026-12-24 · Local Linux proof of concept

Use an in-process Go fixture so the test owns both peers and cleanup.
Only WireGuard UDP crosses the host socket boundary. The HTTP probe uses
the peer's userspace dialer, with no proxy or host TCP fallback.

The first test failed before the fixture existed. The socket lifecycle
test then exposed a duplicate open that could leak the first socket.
The fixed implementation rejects the second open.

Go 1.27.5 passed all four tests, five race-enabled runs, vet and module
verification. Statement coverage reached 88.7%. Maximum CRAP was 5.2.
Dryer found no candidates at 0.8 similarity.

Mutator could not map coverage, so all sites ran without coverage
filtering. Of 25 mutations, tests caught 20 and four did not compile.
One disabled the HTTP header timeout and survived. The suite exercises
complete requests and has no slow-header test. No Android device or
GitHub runner participated in this check.
