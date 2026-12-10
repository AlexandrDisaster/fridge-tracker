# Android Studio completion requirement

For Fridge Tracker, D:\OpenClawProjects\MyApp is the canonical Android Studio project. Worker worktrees are temporary implementation locations, not the final delivery location.

After a finished milestone is integrated and tested, commit the intended changes on its work branch and synchronize that exact commit into the Studio checkout using D:\OpenClaw\Sync-FridgeTracker-Studio.ps1 -Ref <verified-commit>. The local Studio integration branch is codex/studio-phase1. The helper only fast-forwards and never changes main, publishes a release, or discards local edits. If history diverges or Git would overwrite edits, preserve them and resolve the integration deliberately; do not report the task complete while Studio remains stale.

Verify Studio HEAD equals the tested integration commit, inspect remaining local edits and report the project path and commit ready for Run. Local Gradle edits can change the tested toolchain: disclose them and verify the actual Studio checkout where feasible. Never bundle unrelated local modifications into an implementation commit. Keep local.properties, .idea, build outputs and credentials untracked.

This completion rule supersedes older project-specific notes that leave final work only in another worktree. Finished feature-branch commits and local Studio synchronization are authorized; main merges, version bumps and releases still require the user's explicit request. This is a workflow requirement, not a background watcher; do not launch an unattended sync of unfinished worker changes.
