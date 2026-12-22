# CS-Extra

Extra CloudStream extensions (18+). Personal repository.

## Add to CloudStream

Add this repository URL in CloudStream settings:

```
https://raw.githubusercontent.com/kararriyadh6/cs-extra/main/repo/repo.json
```

## Plugins

- **PornHub** — public pages only; no age-verification, login, or paywall bypass.
  Availability depends on the site's regional restrictions.

## Adding another site later

1. Create a new top-level folder (e.g. `NewSite/`) with `build.gradle.kts`,
   `src/main/AndroidManifest.xml`, and Kotlin sources under
   `src/main/kotlin/` (a `MainAPI` provider + a `@CloudstreamPlugin` class).
   Gradle auto-includes every folder that has a `build.gradle.kts`.
2. Add one entry for it to `PLUGINS` in `.github/scripts/make_repo.py`.
3. Push to `main` — GitHub Actions builds all plugins and republishes
   `repo/` (`plugins.json` + `.cs3` files) automatically.

To update a plugin, bump its `version` in its `build.gradle.kts` and in
`.github/scripts/make_repo.py`, then push.
