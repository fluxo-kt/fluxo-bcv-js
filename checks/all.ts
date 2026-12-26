// Runs the CI lanes on this machine: every version cell, not only the root build.
//
//   bun checks/all.ts               every lane
//   bun checks/all.ts dual middle   only these
//
// `./gradlew check` sees one Kotlin, one BCV and one Gradle, while this plugin promises a
// whole range, so any change to its code needs this. The lanes come from build.yml: a copy
// kept here or in a guide would miss the next lane added there.
//
// One lane at a time: most of them include the root build, and two Gradle runs would write
// the same build folders. A red lane does not stop the rest, so one run shows every failure.
const root = `${import.meta.dir}/..`

type Lane = { lane: string; dir: string; run: string }
const workflow = Bun.YAML.parse(await Bun.file(`${root}/.github/workflows/build.yml`).text()) as {
  jobs: { 'lanes-ubuntu': { strategy: { matrix: { include: Lane[] } } } }
}
const lanes = workflow.jobs['lanes-ubuntu'].strategy.matrix.include

const asked = process.argv.slice(2)
const unknown = asked.filter((name) => !lanes.some((l) => l.lane === name))
if (unknown.length > 0) {
  console.error(`No such lane: ${unknown.join(', ')}. Lanes: ${lanes.map((l) => l.lane).join(', ')}`)
  process.exit(2)
}

const failed: string[] = []
for (const { lane, dir, run } of lanes.filter((l) => asked.length === 0 || asked.includes(l.lane))) {
  console.log(`Running ${lane} in ${dir}`)
  const started = performance.now()
  const env = { ...process.env }
  if (run.includes('$JDK17')) {
    const jdk17 = Bun.spawnSync([`${root}/checks/jdk17`], { stderr: 'inherit' })
    if (!jdk17.success) {
      failed.push(lane)
      continue
    }
    env.JDK17 = jdk17.stdout.toString().trim()
  }
  // `--scan` would upload the build to a public server; GitHub runs `shell: bash` with these flags.
  const child = Bun.spawn(['bash', '-eo', 'pipefail', '-c', `exec 2>&1; ${run.replaceAll(' --scan', '')}`], {
    cwd: `${root}/${dir}`,
    env,
    stdout: 'pipe',
  })
  const output = await new Response(child.stdout).text()
  const passed = (await child.exited) === 0
  const seconds = (performance.now() - started) / 1000
  // Judge elapsed time after exit so a slow failure keeps its original diagnostic.
  if (!passed) console.error(output)
  if (!passed || seconds > 300) failed.push(lane)
  const result = !passed ? 'FAIL' : seconds > 300 ? 'OVER 5 min' : seconds > 240 ? 'WARN' : 'ok'
  console.log(`${result} ${lane} (${seconds.toFixed(2)} s)`)
}

if (failed.length > 0) {
  console.error(`Failed lanes: ${failed.join(', ')}. Rerun only them: bun checks/all.ts ${failed.join(' ')}`)
  process.exit(1)
}
