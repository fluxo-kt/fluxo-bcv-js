import fluxo.bcvts.FluxoBcvTsExtension
import fluxo.bcvts.FluxoBcvTsPlugin
import org.gradle.api.Plugin
import org.gradle.api.Project

/** Compiled, never applied: naming every public type of the plugin is the test. */
class TsApiConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        target.plugins.apply(FluxoBcvTsPlugin::class.java)
        target.extensions.configure(FluxoBcvTsExtension::class.java) {
            preferEmbedded.set(true)
            wireToKgpAbi.set(false)
        }
    }
}
