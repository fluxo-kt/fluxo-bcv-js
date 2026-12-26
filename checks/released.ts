// Run the README examples against the published plugin after release. Keep network
// resolution separate from the local matrix, which must also work before publication.
import { appendFileSync, mkdirSync, mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'

const root = join(import.meta.dir, '..')
const examples: string[] = []
Bun.markdown.render(await Bun.file(join(root, 'README.md')).text(), {
  code(body, info) {
    if (info?.language === 'kotlin') examples.push(body)
    return ''
  },
})
const [portal, jitpack, settings, embedded] = examples
if (examples.length !== 4 || !portal || !jitpack || !settings || !embedded ||
    !settings.includes('useModule(') || !embedded.includes('abiValidation {')) {
  throw new Error('Match the release checks to the Kotlin examples in README.md')
}

const scratch = mkdtempSync(join(tmpdir(), 'fluxo-bcv-js-release-'))
try {
  for (const [route, build] of Object.entries({ portal, jitpack, embedded })) {
    const dir = join(scratch, route)
    mkdirSync(join(dir, 'gradle'), { recursive: true })
    // No includeBuild or local Maven repository. Use the same sources and JDK as dual.
    await Bun.$`cp -R ${join(import.meta.dir, 'dual/src')} ${dir}`
    await Bun.$`cp ${join(root, 'gradle/gradle-daemon-jvm.properties')} ${join(dir, 'gradle')}`
    await Bun.$`cp ${join(import.meta.dir, 'no-npm.gradle.kts')} ${dir}`
    await Bun.write(join(dir, 'settings.gradle.kts'),
      (route === 'jitpack' ? settings : '') + '\nrootProject.name = "consumer"\n')
    await Bun.write(join(dir, 'build.gradle.kts'),
      build + '\nrepositories { mavenCentral() }\napply(from = "no-npm.gradle.kts")\n')

    const mode = route === 'embedded' ? 'embedded' : 'external'
    const baseline = join(dir, 'api', mode === 'embedded' ? 'ts' : '', 'consumer.js.d.ts')
    function run(task: string, drift = false) {
      const result = Bun.spawnSync(['./gradlew', '-p', dir, task, '--no-build-cache',
        '--no-configuration-cache'], { cwd: root })
      const log = result.stdout.toString() + result.stderr.toString()
      const expected = drift
        ? result.exitCode === 1 && log.includes('-export declare const releaseDrift: number;')
        : result.success
      if (!expected || !log.includes('[fluxo-bcv-ts] trigger=' + mode + ' preferEmbedded=auto')) {
        throw new Error(`${route} ${task} failed the release check\n${log}`)
      }
    }

    run('tsApiDump')
    if (!(await Bun.file(baseline).text()).includes('function addOne(')) {
      throw new Error(`${route} omitted the known JS export from ${baseline}`)
    }
    run('tsApiCheck')
    appendFileSync(baseline, 'export declare const releaseDrift: number;\n')
    run('tsApiCheck', true)
    console.log(`ok: ${route} dumped addOne, matched the baseline and rejected drift`)
  }
} finally {
  rmSync(scratch, { recursive: true, force: true })
}
