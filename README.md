# 🩹 Nachtalb Patches

[Morphe](https://morphe.software) patches for apps I use.

### How to use these patches

Click the button below, or manually add this repo url to Morphe Manager: https://github.com/Nachtalb/morphe-patches

<a href="https://morphe.software/add-source?github=Nachtalb/morphe-patches">
  <img src=".github/assets/add-to-morphe.svg" alt="Add to Morphe" height="48">
</a>

## 🩹 Patches list

<!-- PATCHES_START -->
> **[v1.1.0-dev.2](https://github.com/Nachtalb/morphe-patches/releases/tag/v1.1.0-dev.2)**&nbsp;&nbsp;&middot;&nbsp;&nbsp;`dev`&nbsp;&nbsp;&middot;&nbsp;&nbsp;**14 patches** across **1 app**&nbsp;&nbsp;&middot;&nbsp;&nbsp;[Full details](PATCHES.md)

| # | App | Patches | Version | Package |
|---|---|---|---|---|
| 1 | [**Twitch**](PATCHES.md#twitch-tvtwitchandroidapp) | 14 | `32.2.0`, `experimental 32.4.0` | [`tv.twitch.android.app`](https://play.google.com/store/apps/details?id=tv.twitch.android.app) |
<!-- PATCHES_END -->

## 🧑‍💻 Development

- Each app has its own package in `patches/src/main/kotlin/io/nachtalb/patches/<app>/` and, when it needs
  code inside the app, its own extension in `extensions/<app>/`. Twitch keeps the `dev.twitchpatches`
  package of [ryykitty/twitch-patched](https://github.com/ryykitty/twitch-patched) it comes from.
- `./gradlew buildAndroid` runs the patch and extension tests and writes `patches/build/libs/patches-*.mpp`.
  It needs a GitHub token with `read:packages` in `GITHUB_ACTOR` / `GITHUB_TOKEN`.
- `npm test` runs the Twitch React Native script tests with plain Node.
- Apply the `.mpp` with [Morphe Desktop](https://github.com/MorpheApp/morphe-desktop) or as a local source
  in Morphe Manager.
- Work on `dev`. Commits are [semantic](https://www.conventionalcommits.org): `feat:` and `fix:` create a
  pre-release there, `chore:` does not. Merging `dev` into `main` (no squash) creates the stable release.
  Morphe Manager reads `main`, or `dev` when "Pre-release patches" is on. Releases are made only by `release.yml`; never edit `patches-list.json`,
  `patches-bundle.json`, `PATCHES.md` or `CHANGELOG.md` by hand.

## 📜 License

Nachtalb Patches are licensed under the [GNU General Public License v3.0](LICENSE), with the additional
terms in [NOTICE](NOTICE).
