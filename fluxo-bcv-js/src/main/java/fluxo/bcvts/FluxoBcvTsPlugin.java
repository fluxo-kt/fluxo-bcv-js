package fluxo.bcvts;

import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.jetbrains.annotations.NotNull;

/**
 * Entry point of the plugin.
 *
 * <p>Java for the reason given in {@link FluxoBcvTsExtension}: convention plugins
 * may name this class. Everything a consumer can reference stays in this source
 * set; the implementation is Kotlin and internal.
 */
public final class FluxoBcvTsPlugin implements Plugin<Project> {
    @Override
    public void apply(@NotNull Project target) {
        TsApiValidation.INSTANCE.activate(target);
    }
}
