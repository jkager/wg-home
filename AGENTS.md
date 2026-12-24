# WG Home development

Read README.md for the behavior and terminology. Keep the decision rule
independent of Android. Write a failing behavioral test before changing
code, then run the relevant suite and record limitations.

Keep production permissions minimal. Explain any new permission or
dependency and review its source. Keep test probes outside the app.
Never log or commit keys, real network settings, or device dumps.
Use disposable test peers and run tests without host network privileges.
Keep release signing separate from untrusted test jobs.

Target Android 17 (API 37) with official WireGuard 1.0.20260315 only.
Keep one emulator configuration. Add compatibility code or other
providers only when a concrete requirement calls for them.
