package fluxo.bcvts;

import org.gradle.api.Incubating;
import org.gradle.api.provider.Property;
import org.jetbrains.annotations.NotNull;

/**
 * Configures {@code .d.ts} API validation behaviour for Kotlin/JS and
 * Kotlin/Wasm-JS targets in 1.1.0+.
 *
 * <p>Java, not Kotlin, on purpose: consumer build logic compiles against this
 * type with the Kotlin compiler embedded in ITS Gradle, which rejects metadata
 * of a newer Kotlin. A Java type carries none, so the plugin's own compiler can
 * move without breaking consumers on older Gradle.
 *
 * <p>Apply via the standard DSL — {@code fluxoBcvTs { … }} — once the
 * {@code io.github.fluxo-kt.binary-compatibility-validator-js} plugin has
 * been applied:
 *
 * <pre>{@code
 * fluxoBcvTs {
 *     preferEmbedded.set(true)   // force KGP-embedded path
 *     wireToKgpAbi.set(true)     // run `:apiCheck` alongside `:checkKotlinAbi`
 * }
 * }</pre>
 *
 * <h2>Lifecycle observable (integration-test contract)</h2>
 *
 * <p>Each configuration run that finds a validator (external BCV or embedded
 * {@code abiValidation}) emits exactly one machine-parseable line to Gradle's
 * lifecycle log, even if BCV's opt-outs then skip the project (a build that
 * reuses a configuration-cache entry skips configuration, so it prints none):
 *
 * <pre>{@code
 * [fluxo-bcv-ts] trigger=<external|embedded> preferEmbedded=<auto|true|false>
 * }</pre>
 *
 * <ul>
 * <li>{@code trigger=external} — external KotlinX BCV plugin drives the pipeline.
 * <li>{@code trigger=embedded} — KGP-embedded {@code abiValidation} drives it.
 * <li>{@code preferEmbedded=auto} — {@link #getPreferEmbedded()} is unset.
 * <li>{@code preferEmbedded=true|false} — it was set to that value.
 * </ul>
 *
 * <p>When the chosen mode differs from the preference (a forced preference
 * that cannot be satisfied, or embedded mode refused for an old BCV), a
 * notice line follows.
 * Format is stable across 1.x minor releases — {@code checks/dual/sweep}
 * asserts it as an exact whole line. External CI
 * integrations can rely on the same shape.
 *
 * <p>Marked {@code @Incubating} while the dual-mode contract beds in: 1.2.0 and
 * 1.3.0 each changed what {@code preferEmbedded} does, so removal of
 * {@code @Incubating} is targeted for 1.4.0, after a release that keeps it.
 */
@Incubating
public interface FluxoBcvTsExtension {
    /**
     * Decides which validator drives the {@code .d.ts} pipeline when both the
     * external KotlinX BCV plugin AND KGP-embedded {@code abiValidation} are
     * active. The choice sets where baselines live and which opt-outs apply:
     *
     * <ul>
     * <li><b>external</b>: BCV's {@code apiDumpDirectory}, BCV's layout ({@code api/} for a
     *   single JVM target, {@code api/<target>/} otherwise), and BCV's
     *   {@code ignoredProjects} / {@code validationDisabled}.
     * <li><b>embedded</b>: KGP's {@code abiValidation { referenceDumpDir }} (default
     *   {@code api/}), always per target ({@code api/ts/}, {@code api/wasmTs/}), and no BCV
     *   opt-outs.
     * </ul>
     *
     * <p>Values:
     * <ul>
     * <li><b>unset / {@code null}</b> (AUTO, the default): the only active validator,
     *   or embedded when both are active (since 1.3.0; external before).
     *   A project upgrading with both active has its {@code .d.ts} baselines
     *   moved: run {@code apiDump} once and commit them, or set {@code false}.
     * <li><b>{@code true}</b>: embedded; falls back to external, with a logged
     *   reason, if embedded validation is not enabled.
     * <li><b>{@code false}</b>: external, keeping the 1.0–1.2 layout; falls back to
     *   embedded, with a logged reason, if the external plugin is absent.
     * </ul>
     *
     * <p>With both active, embedded is never chosen alongside an external BCV
     * older than 0.15: its {@code apiDump} syncs the whole dump dir and would
     * delete the baselines, so external drives, with a logged reason.
     *
     * <p>The resolved choice is printed as the
     * {@code [fluxo-bcv-ts] trigger=… preferEmbedded=…} lifecycle line.
     */
    @Incubating
    @NotNull
    Property<Boolean> getPreferEmbedded();

    /**
     * Wire this plugin's umbrella {@code :apiCheck} task to also run when
     * KGP's {@code :checkKotlinAbi} runs, so {@code ./gradlew checkKotlinAbi}
     * picks up {@code .d.ts} validation in addition to KLIB ABI.
     *
     * <p>Default <b>{@code false}</b> — {@code ./gradlew check} already triggers
     * {@code :apiCheck} via the lifecycle umbrella in both modes. Users
     * invoking {@code :checkKotlinAbi} directly are doing focused KGP work;
     * silently piggy-backing {@code .d.ts} validation would make their fast
     * focused-check unexpectedly slow.
     */
    @Incubating
    @NotNull
    Property<Boolean> getWireToKgpAbi();
}
