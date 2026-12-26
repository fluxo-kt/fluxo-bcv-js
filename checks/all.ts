// Runs the CI lanes on this machine: every version cell, not only the root build.
//
//   bun checks/all.ts               every lane
//   bun checks/all.ts dual middle   only these
//
// `./gradlew check` sees one Kotlin, one BCV and one Gradle, while this plugin promises a
// whole range, so any change to its code needs this. The lanes come from build.yml: a copy
// kept here or in a guide would miss the next lane added there.
//
// Composite builds share plugin outputs. Published consumers only read the
// repository, so they can run alongside each other and the composite builds.
import { mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join, resolve } from 'node:path'

const source = resolve(import.meta.dir, '..')

type Lane = { lane: string; dir: string; prepare?: string; run: string }
const workflow = Bun.YAML.parse(await Bun.file(`${source}/.github/workflows/build.yml`).text()) as {
  jobs: { 'lanes-ubuntu': { strategy: { matrix: { include: Lane[] } } } }
}
const lanes = workflow.jobs['lanes-ubuntu'].strategy.matrix.include

const asked = process.argv.slice(2)
const unknown = asked.filter((name) => !lanes.some((l) => l.lane === name))
if (unknown.length > 0) {
  console.error(`No such lane: ${unknown.join(', ')}. Lanes: ${lanes.map((l) => l.lane).join(', ')}`)
  process.exit(2)
}

// Run in a fresh checkout, because CI does and this folder is never one. Gradle behaves
// differently without its history in `.gradle`: before a task's first run it deletes
// whatever already sits in that task's outputs under `build/`. Reusing this folder hides
// such failures until CI. The copy holds uncommitted and new files too, so an edit is
// tested before its commit. Compiled outputs still come from Gradle's user-wide build cache.
const scratch = mkdtempSync(join(tmpdir(), 'fluxo-bcv-js-lanes-'))
const root = join(scratch, 'checkout')
{
  // A separate index leaves the user's staged files alone.
  const git = Bun.$.cwd(source).env({ ...process.env, GIT_INDEX_FILE: join(scratch, 'index') })
  await git`git read-tree HEAD`
  await git`git add --all`
  const tree = (await git`git write-tree`.text()).trim()
  await Bun.$`git clone --quiet --shared --no-checkout ${source} ${root}`
  await Bun.$`git -C ${root} read-tree --reset -u ${tree}`
}

const failed: string[] = []
const selected = lanes.filter((l) => asked.length === 0 || asked.includes(l.lane))
async function check({ lane, dir, run }: Lane, started = performance.now()) {
  console.log(`Running ${lane} in ${dir}`)
  const env = { ...process.env }
  if (run.includes('$JDK17')) {
    const jdk17 = Bun.spawn([`${root}/checks/jdk17`], { stderr: 'inherit' })
    const home = await new Response(jdk17.stdout).text()
    if (await jdk17.exited !== 0) {
      failed.push(lane)
      return
    }
    env.JDK17 = home.trim()
  }
  // `--scan` would upload the build to a public server; GitHub runs `shell: bash` with these flags.
  const child = Bun.spawn(['bash', '-eo', 'pipefail', '-c', run.replaceAll(' --scan', '')], {
    cwd: `${root}/${dir}`,
    env,
    // Show sweep progress and failures immediately without retaining entire build logs.
    stdout: 'inherit',
    stderr: 'inherit',
  })
  const passed = (await child.exited) === 0
  const seconds = (performance.now() - started) / 1000
  // Judge elapsed time after exit so a slow failure keeps its original diagnostic.
  const overBudget = seconds > 300
  if (!passed || overBudget) failed.push(lane)
  const result = !passed ? 'FAIL' : overBudget ? 'OVER 5 min' : seconds > 240 ? 'WARN' : 'ok'
  console.log(`${result} ${lane} (${seconds.toFixed(2)} s)`)
}

// A failed publish invalidates all its consumers, even if an old jar exists.
const consumers = selected.filter(l => l.prepare)
const published = consumers[0]
const started = performance.now()
const independent: Promise<void>[] = []
if (published?.prepare) {
  const command = resolve(root, published.dir, published.prepare)
  if (consumers.some(l => !l.prepare || resolve(root, l.dir, l.prepare) !== command)) {
    throw new Error('Consumer setup differs. Only share the same publication command.')
  }
  const publish = Bun.spawn([command], { stdout: 'inherit' })
  if (await publish.exited === 0) {
    for (const lane of consumers) independent.push(check(lane, started))
  } else {
    failed.push(...consumers.map(l => l.lane))
  }
}
for (const lane of selected) if (!lane.prepare) await check(lane)
await Promise.all(independent)

if (failed.length > 0) {
  console.error(`Failed lanes: ${failed.join(', ')}. Rerun only them: bun checks/all.ts ${failed.join(' ')}`)
  // Reports and generated files of the failed lane are only here.
  console.error(`The checkout they ran in is kept. Delete it once you have the cause: ${scratch}`)
  process.exit(1)
}
rmSync(scratch, { recursive: true, force: true })
