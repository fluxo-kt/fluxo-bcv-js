# AGENTS.md — fluxo-bcv-js CI / workflows / release

Workflow, release & supply-chain specifics. **Auto-loads only when touching
`.github/`** — root `../AGENTS.md` carries plugin/build/`checks/` knowledge.
CI here is the **recurrence-prevention** from a ~6-month CI outage; the gotchas
below are the scars. ⚠ **Hit something surprising in CI? Add it here AND tell
the user.**

## Workflows
- `build.yml`: builds EVERY PR (any base) + push to `main`/`dev` only (no tags —
  a `v*` tag sits on already-built `main` HEAD). PRs are the gateable pre-merge
  check; concurrency group de-dupes. **NEVER re-add `pull_request:
  branches-ignore`** — it matches the PR *base*, so ignoring `dev` (default
  branch) silently disables builds for every feature PR.
- **Before committing any workflow edit, run `actionlint` with NO arguments** from
  the repo root: that is the scope `actionlint.yml` checks on every PR (all
  workflows). A file argument checks only that file, so a broken sibling you
  also touched stays invisible. YAML parse errors (e.g. an unquoted `: ` in a
  step `name:`) make GitHub reject the whole workflow.
- `codeql.yml`: SAST, advisory, NOT required; builds ONLY `:plugin` (see below).
- `release.yml`: `v*` tags. `pr-fast-forward.yml`: `/ff` merge via PR comment.
  `baselines.yml`: baseline regen on PRs (below). `dependency-submission.yml`:
  submits dep graph that feeds Dependabot alerts.

## Alerts clear on a `dev` merge
Dependabot alerts + dep graph are scoped to the default branch (`dev`) ⇒ a CI/
supply-chain fix CLEARS them once it ff-merges to `dev`; no `main` round-trip.
(Branch model + flow → root AGENTS.md.)

## Dependabot — two ecosystems, two paths
- **Gradle bump-PR** → mergeable. If a Gradle dep changed (esp. KGP / BCV /
  `fluxo-kmp-conf`), run `./updateBaseline` before merge (refreshes
  `dependencies/*.txt` + any drifted api dumps).
- **GH-Actions bump-PR** → **NEVER merge directly.** Kept ONLY as a *detection
  signal*. Authoritative channel = `actions-up` CLI (`actions-up --style sha
  --mode major --min-age-exclude '^fluxo-kt/' --yes` — SHA-pins with a version comment, the provenance a bare
  dependabot `uses:` bump lacks). Apply, push to `dev`, then **close** the
  dependabot PR. Never hand-edit `uses:` SHAs (no provenance trail). **`actions-up` skips releases younger than a day and then pins the newest OLDER one, even below the current pin, and reports success; the exemption keeps our own fresh releases in. After ANY run, check that each changed path exists at its new SHA (`gh api` call below). Before `-y`, read the `--dry-run` list: `--include-branches` turns a branch ref (`@dev`) into the newest release even when that release lacks the action, and still reports success; for each such line, check the path exists at the proposed tag (`gh api repos/<o>/<r>/contents/<path>?ref=<tag>`), and where it does not, pin the pushed branch commit (read with `git rev-parse origin/<branch>`, then that same API check) marked `# actions-up-ignore` with the reason.**

## Branch ruleset `protect-integration-branches`
Protects `dev`+`main`. **NO in-repo file** (GitHub-side config) — query via
`gh api repos/<owner>/<repo>/rulesets` (don't hardcode the numeric id; it
changes on recreate). Required contexts = EXACTLY the names of build.yml's
`verdict-*` jobs, `Build and check on {ubuntu,windows}` (why no macOS:
comment above `jobs:` there). Each verdict
`needs:` only its own OS's lane jobs (one job per lane, so wall time is the
slowest lane), keeping each context true for its OS. Each is pinned `integration_id: 15368`
(github-actions) so a same-named context from another app can't satisfy the
gate. Uses the `non_fast_forward` rule (blocks force-push), NOT `pull_request`
— so the `/ff` bot's legit ff-push of an already-green SHA still merges.
`bypass_actors=[{OrganizationAdmin, always}]`: the solo founder (org owner)
direct-pushes `dev`/`main` with no PR ceremony, while the `/ff` bot (a
github-actions *app*, not an org-admin user) + external contributors stay gated
by required checks ⇒ a red dependabot/feature *auto-merge* is still blocked (the
recurrence target). Reset `bypass_actors=[]` to re-impose PR-only on everyone.
CodeQL is deliberately NOT required (advisory).
- **Corollary trap — NEVER add a file-path filter (`paths-ignore` OR `paths`)
  to build.yml's `pull_request` trigger.** An `on:`-level path filter emits no
  check runs for a non-matching PR → the required contexts never report → every
  docs-only PR is PERMANENTLY BLOCKED from merge (reproduced PR #48). Both keys
  skip identically ⇒ the invariant is "no path filter on the required trigger",
  machine-enforced by build.yml's "Forbid path filters on the pull_request
  trigger" step. The `push` trigger has NO `paths-ignore` either (owner
  direct-pushes are its only pushes — `/ff` is GITHUB_TOKEN-suppressed; the
  badge reads dev HEAD's build check-run → a docs-only push must still build).
  Rename a build.yml verdict job NAME ⇒ update the ruleset's required contexts in
  lockstep, or the gate silently stops matching.

## README build badge = shields.io check-runs badge, NOT the Actions badge
The workflow badge (`build.yml/badge.svg`) shows the latest *run on the branch*;
bot-`/ff` merges trigger no build.yml run on `dev` (GITHUB_TOKEN push
suppression; only the `schedule` and owner pushes build it) → it froze on a
stale RED run while every PR was green. A scheduled run adds check runs to dev
HEAD, so upstream drift on an unchanged `dev` can turn the shields badge red. The
shields badge reads dev HEAD's per-SHA check status (same source the ruleset
gates on, always fresh, zero compute):
`…/github/check-runs/<owner>/<repo>/dev?nameFilter=Build%20and%20check%20on%20ubuntu&label=Build`.
`nameFilter` is EXACT-match → pins ubuntu (both OSes run the same lanes; both
are ruleset-required on an immutable-between-merges `dev` ⇒ ubuntu-green ⟺
all-green, except owner bypass pushes; EXCLUDES advisory CodeQL). A job rename detaches the
badge → renders grey "unknown" (NOT red) → update `nameFilter` in lockstep.
Tracks `dev`, not `main`.

## GITHUB_TOKEN push suppression (load-bearing in several workflows)
GitHub does NOT fire `push:`/`pull_request:closed`-triggered workflows on
GITHUB_TOKEN pushes (recursion guard). The `/ff` bot merges via a GITHUB_TOKEN
push, so:
- **`dependency-submission.yml` MUST keep `workflow_dispatch` + `schedule`** —
  its `push:` never fires on a bot-merged `dev`, so the graph would rot → stale/
  late Dependabot alerts. After a dep-changing merge, refresh now: `gh workflow
  run dependency-submission.yml --ref dev` (your token, not suppressed); the
  weekly `schedule` is the hands-off backstop.
- **`build.yml` MUST keep its `schedule`**: it is the only routine `dev` build,
  and PRs can read Actions caches only from their own ref and `dev`. Without it
  every PR's first run downloads all dependencies cold, which costs several
  times the lane's own work. PRs stay read-only (setup-gradle's
  default), so caches never pile up per PR and no cleanup workflow is needed.
  Required checks still come from the PR run, attached to the merged SHA. After
  a dependency-changing merge, seed now: `gh workflow run build.yml --ref dev`.
- **`baselines.yml` MUST dispatch `build.yml` after pushing baselines**
  (`gh workflow run build.yml --ref <head branch>`, needs `actions: write`).
  Its push starts no workflow, so without the dispatch the new head never gets
  the ruleset's required contexts and the PR cannot merge. It regenerates
  automatically on Dependabot Gradle PRs (dependency-guard files only; API
  dumps and Detekt/Lint baselines stay out so a dependency's effect fails a
  check for review) and fully on any same-repo PR labelled `baseline-regen`.
  Same design as fluxo's workflow, whose header comment carries the security
  reasoning: `pull_request`, read-only regen, patch accepted only for baseline
  paths by a job that runs no PR code.
- **The caches on `dev` must fit GitHub's free 10 GB repo limit.** Only `dev`
  writes caches (setup-gradle is read-only on every other ref): each
  build.yml lane job saves its own Gradle-home entries, and CodeQL saves its
  own, so a new lane, target or toolchain download grows the total. Past the
  limit GitHub evicts least-recently-used entries, including ones the same run
  needs, and setup-gradle does not re-save an evicted entry while its job key
  still matches, so the loss lasts until the next `dev` commit. After such a
  change, compare `gh api repos/{owner}/{repo}/actions/cache/usage` with the
  sizes of entries the latest `dev` run accessed (`gh cache list --json
  key,lastAccessedAt,sizeInBytes`). The KMP check cells run no npm and
  download no Node.js partly for this reason (see their build scripts).
  Wrapper zips stay cached: downloading Gradle in every lane costs more lane
  time than the cache space they save.

## `${{ !env.X }}` / bare `env.X` in a boolean position = constant, not condition
GitHub coerces a non-empty string → `true`, and an `env:` value is ALWAYS a
string, so the literal `"false"` is truthy. `cache-read-only: ${{
!env.IS_DEFAULT_BRANCH }}` pinned to a constant `false`; `if: … ||
env.IS_DEFAULT_BRANCH` was always-true. actionlint does NOT flag it (valid
syntax, dead semantics). Use the boolean comparison directly (`github.ref ==
format('refs/heads/{0}', …)`) or `env.X == 'true'`; never negate/branch on a
bare string env.

## Maven Dependabot alerts on build tooling ⇒ fix the dep-graph filter, NOT deps
`dependency-submission.yml` submits `include-configurations: "^runtimeClasspath$"`
(positive allow-list = shipped deps only). A negative name filter (the old
`^(?!(classpath)).*`) leaks the settings plugin-resolution classpath
(Develocity→protobuf/grpc; Sigstore/kmp-conf→BouncyCastle; commons-io) because
it isn't named `classpath`. If a NEW never-shipped coord alerts under
`manifest=settings.gradle.kts`, the filter regressed — don't bump/dismiss the dep.

## CodeQL advisory (`codeql.yml`)
The java-kotlin extractor hard-fails (`KotlinVersionTooRecentError`) on Kotlin
newer than its bundled ceiling — github/codeql pins one compiled extractor per
Kotlin (`versions.bzl`), no skip switch. While CodeQL ran in `build.yml` it
traced the `checks/*` smoke builds (compiling `kotlinLatest`, an RC) → killed the
matrix ~6mo. So it lives alone, builds ONLY `:plugin` (at the repo's
stable Kotlin; `checks/*` are fixtures, not scan targets), through `classes`
because the public types are Java and only compiled code is analysed. Build step needs
`--no-daemon` + `-Pkotlin.compiler.execution.strategy=in-process` (both daemons
escape tracing) + `--no-build-cache --rerun-tasks` (a cache hit ⇒ empty DB / "no
source seen"). Action SHA-pinned but `tools:` omitted so the bundle/ceiling
floats. **Advisory by design: goes red when repo Kotlin crosses the ceiling**
(log reads `Kotlin version X is too recent … supports versions below Y`) and
turns green again once a newer bundle raises the ceiling; never blocks merges.

## No OSSF Scorecard (added 1.1.0, removed `5d7bff3`)
Its generic repo-hygiene checklist is structurally N/A for a solo stop-gap:
nearly every finding was noise (CodeReview/Fuzzing/CII want a team;
BinaryArtifacts flags the *required* wrapper jars; Token-Permissions flags the
*necessary* `security-events: write`). Useful checks are covered elsewhere —
pinning via `actions-up`, freshness via Dependabot; the lone real gap
(SecurityPolicy) is closed by `SECURITY.md`. **Decision rule (vs CodeQL, kept):
advisory tooling earns its keep only when findings are actionable for THIS repo
— Scorecard's never were, so don't re-add.**

- **Before pushing ANY change to a workflow or composite action, run it locally under `act` and read the outputs a later step consumes.** Running its script alone never exercises the action wiring (inputs, outputs, the caller's `if:`); a push is the only other test, paid with a CI round or a broken release. `act` needs a running Docker daemon (set `DOCKER_HOST` to its socket when it is not `/var/run/docker.sock`); bash-and-curl steps run on `-P <the job`s runs-on label>=buildpack-deps:bookworm-curl`. The fluxo-kmp-conf action at an unpushed `@dev` runs from its local checkout with `--local-repository fluxo-kt/fluxo-kmp-conf@dev=<path>`, so its push never has to come first. `act` and `actionlint` never apply this repo`s own policy, which judges workflow AND guide text: before committing any such edit, run `./gradlew check`. Name in the commit body each step run with faked secrets or OIDC.

## Release (`release.yml`) — Sigstore + idempotency

- **"Is this version already published?" comes ONLY from the shared `fluxo-kt/fluxo-kmp-conf/.github/actions/published-state` action** (retries rate limits, fails on an undecided answer); never add a probe here, fix it there. Every one-shot `curl` in CI carries `--retry 5 --retry-connrefused --retry-max-time 300` (a polling loop is its own retry): one unretried 429 from Maven Central once failed a whole release.
*(Why signing is RELEASE-gated, in `build.gradle.kts` → root AGENTS.md.)*
- **Idempotent vs Plugin Portal duplicates**: a "Probe Plugin Portal for
  existing version" step short-circuits `publishPlugins` when the marker POM
  already resolves at the tagged version; Sigstore still fires via the alternate
  "Sign artefacts (when publish was skipped)" path, so re-tags produce valid
  bundles (OIDC identity stays `release.yml@refs/tags/v*`). Eliminates "tag
  pushed but downstream step failed → can't re-push the same tag": delete tag,
  re-tag, re-push.
- **The tag push is the whole release decision: the run's last step publishes the GitHub Release** that `gh_release` opened as a draft, once the plugin and signatures are up. NEVER end a release run green with the draft still hidden.
- **`dev.sigstore.sign 2.x` writes `.sigstore.json`** (v0.x `.sigstore`, v1.x
  `.sigstore.bundle`, v2.x `.sigstore.json`). release.yml's asset-attach `find`
  covers all three via alternation — keep the union on bumps, do NOT narrow.
- **Asset-name disambiguation**: `pluginMaven` + `fluxo-bcv-tsPluginMarkerMaven`
  each emit a `pom-default.xml.sigstore.json`; `gh release upload` derives the
  asset name from basename, unique per release → same-basename files collide
  (HTTP 422). `--clobber` only fixes same-name re-runs, not distinct-content
  same-basename in one command; `gh`'s `file#displayName` sets the LABEL not the
  NAME. Fix: release.yml renames on disk to prefix each bundle with its
  publication name (from the parent `sigstoreSign…Publication` task dir).
  Unconditional, so adding future Sigstore outputs can't regress the gate.
