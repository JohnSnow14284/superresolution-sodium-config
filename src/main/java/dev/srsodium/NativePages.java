package dev.srsodium;

import io.homo.superresolution.api.QualityPreset;
import io.homo.superresolution.api.config.values.single.BooleanValue;
import io.homo.superresolution.api.config.values.single.EnumValue;
import io.homo.superresolution.api.config.values.single.FloatValue;
import io.homo.superresolution.api.registry.AlgorithmDescription;
import io.homo.superresolution.api.registry.AlgorithmRegistry;
import io.homo.superresolution.api.registry.framegeneration.FrameGenerationGroups;
import io.homo.superresolution.api.registry.framegeneration.FrameGenerationRegistry;
import io.homo.superresolution.api.registry.lowlatency.LowLatencyGroups;
import io.homo.superresolution.api.registry.lowlatency.LowLatencyRegistry;
import io.homo.superresolution.common.config.SuperResolutionConfig;
import io.homo.superresolution.common.config.special.SpecialConfigDescription;
import io.homo.superresolution.common.framegeneration.FrameGeneration;
import io.homo.superresolution.common.framegeneration.FrameGenerationDescriptions;
import io.homo.superresolution.common.framegeneration.FrameGenerationMode;
import io.homo.superresolution.common.lowlatency.LowLatency;
import io.homo.superresolution.common.presentation.api.PresentationBackendType;
import io.homo.superresolution.common.workmode.SRWorkModeManager;
import it.unimi.dsi.fastutil.Pair;
import net.caffeinemc.mods.sodium.api.config.ConfigState;
import net.caffeinemc.mods.sodium.api.config.StorageEventHandler;
import net.caffeinemc.mods.sodium.api.config.option.Range;
import net.caffeinemc.mods.sodium.api.config.structure.*;
import net.caffeinemc.mods.sodium.client.config.ConfigManager;
import net.minecraft.Util;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static io.homo.superresolution.common.config.SuperResolutionConfig.*;

public final class NativePages {
    private static final String SR = "superresolution.screen.config.";
    private static final String BRIDGE = "sr_sodium_config.";
    private static final ResourceLocation ALGORITHM = id("algorithm");
    private static final ResourceLocation EXPERIMENTAL = id("enable_experimental_algorithms");
    private static final StorageEventHandler SAVE = () -> SuperResolutionConfig.SPEC.save();

    private NativePages() {
    }

    public static void register(ConfigBuilder builder) {
        var mod = builder.registerOwnModOptions()
                .setIcon(ResourceLocation.fromNamespaceAndPath("super_resolution", "textures/gui/logo.png"));
        registerGeneral(builder, mod);
        registerAlgorithms(builder, mod);
        registerAdvanced(builder, mod);
        registerDebug(builder, mod);
    }

    private static void registerGeneral(ConfigBuilder builder, ModOptionsBuilder mod) {
        var page = builder.createOptionPage().setName(Component.translatable(SR + "section.general"));
        var scaling = builder.createOptionGroup().setName(Component.translatable(BRIDGE + "scaling"));
        scaling.addOption(toggle(builder, "enable_upscale", ENABLE_UPSCALE, enabled -> {
            // A title screen without an active rendering mode can still store the user's preference.
            if (!setEnableUpscale(enabled)) ENABLE_UPSCALE.set(enabled);
        }));
        scaling.addOption(builder.createEnumOption(ALGORITHM, Algorithm.class)
                .setName(Component.translatable(BRIDGE + "algorithm"))
                .setTooltip(Component.translatable(BRIDGE + "algorithm.tip"))
                .setDefaultProvider(state -> Algorithm.forCode(UPSCALE_ALGO.getDefault()))
                .setElementNameProvider(Algorithm::displayName)
                .setAllowedValuesProvider(state -> availableAlgorithms(state.readBooleanOption(EXPERIMENTAL)),
                        EXPERIMENTAL, ConfigState.UPDATE_ON_REBUILD)
                .setBinding(NativePages::applyAlgorithm, () -> Algorithm.forCode(UPSCALE_ALGO.get()))
                .setStorageHandler(SAVE));
        scaling.addOption(slider(builder, "upscale_ratio", UPSCALE_RATIO, 50, 400,
                SuperResolutionConfig::getUpscaleRatio, ratio -> {
                    if (getUpscaleAlgorithm().isCustomUpscaleRatio()) setUpscaleRatio(ratio);
                })
                .setRangeProvider(state -> new Range(Math.round(getMinUpscaleRatio() * 100), 400, 1),
                        ConfigState.UPDATE_ON_REBUILD)
                .setEnabledProvider(state -> {
                    var algorithm = state.readEnumOption(ALGORITHM, Algorithm.class);
                    var description = algorithm.description();
                    return algorithm != Algorithm.NONE && description != null && description.isCustomUpscaleRatio();
                }, ALGORITHM).setControlHiddenWhenDisabled(true));
        scaling.addOption(builder.createEnumOption(id("quality_preset"), PresetSlot.class)
                .setName(Component.translatable(BRIDGE + "quality"))
                .setTooltip(Component.translatable(BRIDGE + "quality.tip"))
                .setDefaultValue(PresetSlot.FIRST)
                .setAllowedValuesProvider(state -> PresetSlot.allowed(
                        fixedPresets(state.readEnumOption(ALGORITHM, Algorithm.class).description()).size()), ALGORITHM)
                .setEnabledProvider(state -> !fixedPresets(state.readEnumOption(ALGORITHM, Algorithm.class).description()).isEmpty(),
                        ALGORITHM).setControlHiddenWhenDisabled(true)
                .setElementNameProvider(NativePages::presetLabel)
                .setBinding(NativePages::applyPreset, NativePages::currentPreset)
                .setStorageHandler(SAVE));
        scaling.addOption(slider(builder, "sharpness", SHARPNESS, 0, 100, SHARPNESS::get,
                SuperResolutionConfig::setSharpness));
        scaling.addOption(toggle(builder, "auto_hide_shaderpack_disabled_algorithms",
                AUTO_HIDE_SHADERPACK_DISABLED_ALGORITHMS, AUTO_HIDE_SHADERPACK_DISABLED_ALGORITHMS::set));
        page.addOptionGroup(scaling);

        var presentation = builder.createOptionGroup().setName(Component.translatable(SR + "category.presentation"));
        presentation.addOption(choice(builder, "presentation_backend", PRESENTATION_BACKEND,
                SuperResolutionConfig::setPresentationBackend)
                .setAllowedValues(EnumSet.of(PresentationBackendType.OPENGL, PresentationBackendType.VULKAN))
                .setTooltip(restart("presentation_backend")));
        presentation.addOption(choice(builder, "capture_mode", CAPTURE_MODE, SuperResolutionConfig::setCaptureMode));
        presentation.addOption(toggle(builder, "pause_game_on_gui", PAUSE_GAME_ON_GUI, PAUSE_GAME_ON_GUI::set));
        page.addOptionGroup(presentation);

        var latency = builder.createOptionGroup().setName(Component.translatable(SR + "category.low_latency"));
        latency.addOption(builder.createEnumOption(id("low_latency_mode"), Latency.class)
                .setName(Component.translatable(SR + "options.label.low_latency_mode"))
                .setTooltip(Component.translatable(SR + "options.tooltip.low_latency_mode"))
                .setElementNameProvider(mode -> Component.translatable("superresolution.algorithm.low_latency."
                        + mode.name().toLowerCase(Locale.ROOT)))
                .setDefaultValue(Latency.NONE)
                .setAllowedValuesProvider(state -> {
                    boolean available = LowLatencyRegistry.getDescriptions().values().stream()
                            .anyMatch(desc -> LowLatencyGroups.NV_REFLEX.equals(desc.getGroup())
                                    && desc.getRequirement().check().support());
                    return available || getLowLatencyMode().equals(LowLatencyGroups.NV_REFLEX.getId())
                            ? EnumSet.allOf(Latency.class) : EnumSet.of(Latency.NONE);
                }, ConfigState.UPDATE_ON_REBUILD)
                .setBinding(mode -> {
                    String id = mode == Latency.NV_REFLEX ? LowLatencyGroups.NV_REFLEX.getId() : LowLatencyGroups.NONE.getId();
                    setLowLatencyMode(id);
                    LowLatency.setMode(id);
                }, () -> getLowLatencyMode().equals(LowLatencyGroups.NV_REFLEX.getId()) ? Latency.NV_REFLEX : Latency.NONE)
                .setStorageHandler(SAVE));
        var latencyOptions = new HashSet<String>();
        LowLatencyRegistry.getDescriptions().entrySet().stream().sorted(java.util.Map.Entry.comparingByKey())
                .forEach(entry -> addSpecials(builder, latency, "latency", entry.getValue().getOptionDescriptions(), latencyOptions));
        page.addOptionGroup(latency);

        var frames = builder.createOptionGroup().setName(Component.translatable(SR + "category.frame_generation"));
        frames.addOption(builder.createEnumOption(id("frame_generation_provider"), FrameProvider.class)
                .setName(Component.translatable(SR + "options.label.frame_generation_provider"))
                .setTooltip(Component.translatable(SR + "options.tooltip.frame_generation_provider"))
                .setElementNameProvider(provider -> provider == FrameProvider.AUTO
                        ? Component.translatable(BRIDGE + "auto") : FrameGenerationGroups.DLSS_FG.getDisplayName())
                .setDefaultValue(FrameProvider.AUTO)
                .setEnabledProvider(state -> FrameGeneration.isSupported(), ConfigState.UPDATE_ON_REBUILD)
                .setBinding(provider -> setFrameGenerationProvider(provider == FrameProvider.AUTO
                        ? FrameGenerationDescriptions.AUTO_ID : FrameGenerationGroups.DLSS_FG.getId()),
                        () -> getFrameGenerationProvider().equals(FrameGenerationGroups.DLSS_FG.getId())
                                ? FrameProvider.DLSS : FrameProvider.AUTO)
                .setStorageHandler(SAVE));
        frames.addOption(choice(builder, "frame_generation", FRAME_GENERATION_MODE, FrameGeneration::setFrameGenerationMode)
                .setBinding(FrameGeneration::setFrameGenerationMode, FrameGeneration::displayedMode)
                .setElementNameProvider(mode -> Component.translatable(mode.translationKey()))
                .setAllowedValuesProvider(state -> {
                    var values = EnumSet.of(FrameGenerationMode.OFF);
                    java.util.Collections.addAll(values, FrameGeneration.availableModes());
                    return values;
                }, ConfigState.UPDATE_ON_REBUILD)
                .setEnabledProvider(state -> FrameGeneration.isSupported(), ConfigState.UPDATE_ON_REBUILD));
        var seen = new HashSet<String>();
        FrameGeneration.mode();
        FrameGenerationRegistry.getDescriptions().entrySet().stream().sorted(java.util.Map.Entry.comparingByKey())
                .forEach(entry -> addSpecials(builder, frames, "framegen", entry.getValue().getOptionDescriptions(), seen));
        page.addOptionGroup(frames);
        mod.addPage(page);
    }

    private static void registerAlgorithms(ConfigBuilder builder, ModOptionsBuilder mod) {
        var page = builder.createOptionPage().setName(Component.translatable(SR + "section.algorithm"));
        SPECIAL.description.entrySet().stream().sorted(java.util.Map.Entry.comparingByKey()).forEach(entry -> {
            var info = entry.getValue();
            var options = info.left().getDescriptions();
            if (!options.isEmpty()) {
                var group = builder.createOptionGroup().setName(Component.literal(info.right()));
                addSpecials(builder, group, "algorithm/" + entry.getKey(), options.values(), new HashSet<>());
                page.addOptionGroup(group);
            }
        });
        mod.addPage(page);
    }

    private static void registerAdvanced(ConfigBuilder builder, ModOptionsBuilder mod) {
        var page = builder.createOptionPage().setName(Component.translatable(SR + "section.advanced"));
        page.addOption(toggle(builder, "skip_init_vulkan", SKIP_INIT_VULKAN, SuperResolutionConfig::setSkipInitVulkan)
                .setTooltip(restart("skip_init_vulkan")));
        page.addOption(toggle(builder, "enable_compat_shader_compiler", ENABLE_COMPAT_SHADER_COMPILER, ENABLE_COMPAT_SHADER_COMPILER::set));
        page.addOption(toggle(builder, "flip_vk_gl_interop_resources_y", FLIP_VK_GL_INTEROP_RESOURCES_Y, FLIP_VK_GL_INTEROP_RESOURCES_Y::set));
        page.addOption(choice(builder, "internal_texture_format", INTERNAL_TEXTURE_FORMAT, SuperResolutionConfig::setInternalTextureFormat));
        page.addOption(toggle(builder, "enable_detailed_profiling", ENABLE_DETAILED_PROFILING, ENABLE_DETAILED_PROFILING::set));
        // Upstream only permits turning this legacy mode off.
        page.addOption(toggle(builder, "enable_unstable_incompatible_shader_support", ENABLE_UNSTABLE_INCOMPATIBLE_SHADER_SUPPORT,
                enabled -> { if (!enabled) setEnableUnstableIncompatibleShaderSupport(false); })
                .setEnabledProvider(state -> isEnableUnstableIncompatibleShaderSupport(), ConfigState.UPDATE_ON_REBUILD)
                .setTooltip(restart("enable_unstable_incompatible_shader_support")));
        if (Util.getPlatform() == Util.OS.WINDOWS) {
            page.addOption(toggle(builder, "enable_optiscaler", ENABLE_OPTISCALER, ENABLE_OPTISCALER::set)
                    .setTooltip(restart("enable_optiscaler")));
            page.addOption(builder.createExternalButtonOption(id("optiscaler_dll"))
                    .setName(Component.translatable(SR + "options.label.optiscaler_dll"))
                    .setTooltip(restart("optiscaler_dll"))
                    .setScreenConsumer(screen -> pickOptiScalerDll()));
        }
        mod.addPage(page);

        var experimental = builder.createOptionPage().setName(Component.translatable(SR + "section.experimental"));
        experimental.addOption(toggle(builder, "enable_experimental_algorithms", ENABLE_EXPERIMENTAL_ALGORITHMS,
                ENABLE_EXPERIMENTAL_ALGORITHMS::set));
        experimental.addOption(toggle(builder, "enable_dlss_ray_reconstruction", ENABLE_DLSS_RAY_RECONSTRUCTION,
                ENABLE_DLSS_RAY_RECONSTRUCTION::set).setTooltip(restart("enable_dlss_ray_reconstruction")));
        experimental.addOption(toggle(builder, "enable_iris_extension", ENABLE_IRIS_EXTENSION, SuperResolutionConfig::setEnableIrisExtension)
                .setTooltip(restart("enable_iris_extension")));
        mod.addPage(experimental);
    }

    private static void registerDebug(ConfigBuilder builder, ModOptionsBuilder mod) {
        var page = builder.createOptionPage().setName(Component.translatable(SR + "section.debug"));
        page.addOption(toggle(builder, "enable_debug", ENABLE_DEBUG, SuperResolutionConfig::setEnableDebug));
        page.addOption(toggle(builder, "debug_dump_shader", DEBUG_DUMP_SHADER, DEBUG_DUMP_SHADER::set));
        page.addOption(toggle(builder, "enable_imgui", ENABLE_IMGUI, ENABLE_IMGUI::set));
        page.addOption(toggle(builder, "enable_present_indicator", ENABLE_PRESENT_INDICATOR, ENABLE_PRESENT_INDICATOR::set));
        mod.addPage(page);
    }

    private static void addSpecials(ConfigBuilder builder, OptionGroupBuilder group, String prefix,
                                    Iterable<SpecialConfigDescription<?>> options, Set<String> seen) {
        for (var option : options) {
            if (seen.add(option.getKey())) {
                group.addOption(special(builder, prefix, option));
            }
        }
    }

    private static OptionBuilder special(ConfigBuilder builder, String prefix, SpecialConfigDescription<?> option) {
        var optionId = id(prefix + "/" + option.getKey().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_./-]", "_"));
        var consumer = option.getSaveConsumerAsObject();
        var result = switch (option.getType()) {
            case BOOLEAN -> builder.createBooleanOption(optionId)
                    .setDefaultValue((Boolean) option.getDefaultValue())
                    .setBinding(consumer::accept, () -> (Boolean) option.getValue()).setStorageHandler(SAVE);
            case FLOAT -> specialFloat(builder, optionId, option, consumer);
            case ENUM -> specialEnum(builder, optionId, option, consumer, (Enum<?>) option.getDefaultValue());
            default -> throw new IllegalArgumentException("Unsupported SR config option " + option.getKey());
        };
        var tooltip = option.getTooltip().filter(text -> !text.getString().isBlank()).orElse(option.getName());
        return result.setName(option.getName()).setTooltip(option.isRequiresRestartGame() ? withRestart(tooltip) : tooltip)
                .setEnabledProvider(state -> option.getRequirement().check().support(), ConfigState.UPDATE_ON_REBUILD);
    }

    private static IntegerOptionBuilder specialFloat(ConfigBuilder builder, ResourceLocation id,
                                                     SpecialConfigDescription<?> option, Consumer<Object> consumer) {
        Pair<Float, Float> range = option.getValueRange();
        return builder.createIntegerOption(id).setRange(Math.round(range.left() * 100), Math.round(range.right() * 100), 1)
                .setDefaultValue(Math.round((Float) option.getDefaultValue() * 100))
                .setBinding(value -> consumer.accept(value / 100f), () -> Math.round((Float) option.getValue() * 100))
                .setValueFormatter(NativePages::decimal).setStorageHandler(SAVE);
    }

    @SuppressWarnings("unchecked")
    private static <E extends Enum<E>> EnumOptionBuilder<E> specialEnum(ConfigBuilder builder, ResourceLocation id,
            SpecialConfigDescription<?> option, Consumer<Object> consumer, Enum<?> fallback) {
        E value = (E) fallback;
        Class<E> type = value.getDeclaringClass();
        return builder.createEnumOption(id, type).setDefaultValue(value)
                .setBinding(consumer::accept, () -> type.cast(option.getValue()))
                .setElementNameProvider(element -> option.getValueNameSupplierAsObject().apply(element)
                        .filter(name -> !name.getString().isBlank()).orElseGet(() -> Component.literal(element.name())))
                .setAllowedValuesProvider(state -> {
                    EnumSet<E> values = EnumSet.noneOf(type);
                    for (E element : type.getEnumConstants()) {
                        if (option.getItemEnableRequirementAsObject().test(element) || element == option.getValue()) {
                            values.add(element);
                        }
                    }
                    return values;
                }, ConfigState.UPDATE_ON_REBUILD).setStorageHandler(SAVE);
    }

    private static BooleanOptionBuilder toggle(ConfigBuilder builder, String key, BooleanValue value, Consumer<Boolean> save) {
        return builder.createBooleanOption(id(key)).setName(label(key)).setTooltip(tooltip(key, value.getComment()))
                .setDefaultProvider(state -> value.getDefault()).setBinding(save, value::get).setStorageHandler(SAVE);
    }

    private static IntegerOptionBuilder slider(ConfigBuilder builder, String key, FloatValue value, int min, int max,
                                                Supplier<Float> load, Consumer<Float> save) {
        return builder.createIntegerOption(id(key)).setName(label(key)).setTooltip(tooltip(key, value.getComment()))
                .setRange(min, max, 1).setValueFormatter(NativePages::decimal)
                .setDefaultValue(Math.round(value.getDefault() * 100)).setBinding(v -> save.accept(v / 100f),
                        () -> Math.round(load.get() * 100)).setStorageHandler(SAVE);
    }

    private static <E extends Enum<E>> EnumOptionBuilder<E> choice(ConfigBuilder builder, String key, EnumValue<E> value, Consumer<E> save) {
        E fallback = value.getDefault();
        return builder.createEnumOption(id(key), fallback.getDeclaringClass())
                .setName(label(key)).setTooltip(tooltip(key, value.getComment())).setDefaultValue(fallback)
                .setElementNameProvider(element -> Component.literal(element.name()))
                .setBinding(save, value::get).setStorageHandler(SAVE);
    }

    private static Component decimal(int value) {
        int decimals = value % 100;
        return Component.literal((value / 100) + (decimals < 10 ? ".0" : ".") + decimals);
    }

    private static Component label(String key) {
        return Component.translatableWithFallback(SR + "options.label." + key, key.replace('_', ' '));
    }

    private static Component tooltip(String key, String fallback) {
        Component tooltip = Component.translatableWithFallback(SR + "options.tooltip." + key, fallback);
        return tooltip.getString().isBlank() ? label(key) : tooltip;
    }

    private static Component restart(String key) {
        return withRestart(tooltip(key, ""));
    }

    private static Component withRestart(Component tooltip) {
        return tooltip.copy().append(Component.literal("\n")).append(Component.translatable(BRIDGE + "restart"));
    }

    private static ResourceLocation id(String key) {
        return ResourceLocation.fromNamespaceAndPath("sr_sodium_config", key);
    }

    private static Set<Algorithm> availableAlgorithms(boolean experimental) {
        var choices = EnumSet.of(Algorithm.NONE, Algorithm.forCode(UPSCALE_ALGO.get()));
        var disabled = SRWorkModeManager.getCurrentState().disabledAlgorithms();
        for (Algorithm option : Algorithm.values()) {
            var algorithm = option.description();
            if (algorithm != null && !disabled.contains(option.code) && (experimental || !option.experimental)
                    && AlgorithmRegistry.isAlgorithmSupported(algorithm) && UPSCALE_ALGO.isValid(option.code)) {
                choices.add(option);
            }
        }
        return choices;
    }

    private static void applyAlgorithm(Algorithm option) {
        var description = option.description();
        if (description != null && setUpscaleAlgorithm(description)) {
            applyRatio(getUpscaleRatio());
            if (SRWorkModeManager.isCurrentMode(SRWorkModeManager.SHADER_COMPAT)) {
                SRWorkModeManager.reloadShaderPack();
            }
        }
    }

    private static void applyRatio(float ratio) {
        var algorithm = getUpscaleAlgorithm();
        if (!algorithm.isCustomUpscaleRatio() && !algorithm.getQualityPresets().isEmpty()) {
            ratio = nearestPreset(algorithm, ratio);
        }
        setUpscaleRatio(ratio);
    }

    private static float nearestPreset(AlgorithmDescription<?> algorithm, float ratio) {
        return algorithm.getQualityPresets().stream().min(Comparator.comparingDouble(preset -> Math.abs(preset.getUpscaleRatio() - ratio)))
                .orElseThrow().getUpscaleRatio();
    }

    private static List<QualityPreset> fixedPresets(AlgorithmDescription<?> algorithm) {
        return algorithm == null || algorithm.isCustomUpscaleRatio() ? List.of() : algorithm.getQualityPresets();
    }

    private static Component presetLabel(PresetSlot slot) {
        var config = ConfigManager.CONFIG;
        var algorithm = config == null ? getUpscaleAlgorithm() : config.readEnumOption(ALGORITHM, Algorithm.class).description();
        var presets = fixedPresets(algorithm);
        if (slot.ordinal() >= presets.size()) return Component.translatable(BRIDGE + "auto");
        var preset = presets.get(slot.ordinal());
        return preset.getName() == null ? decimal(Math.round(preset.getUpscaleRatio() * 100)) : preset.getName();
    }

    private static PresetSlot currentPreset() {
        var presets = fixedPresets(getUpscaleAlgorithm());
        float ratio = getUpscaleRatio();
        int closest = 0;
        float distance = Float.POSITIVE_INFINITY;
        for (int index = 0; index < presets.size(); index++) {
            float difference = Math.abs(presets.get(index).getUpscaleRatio() - ratio);
            if (difference < distance) {
                closest = index;
                distance = difference;
            }
        }
        return PresetSlot.at(closest);
    }

    private static void applyPreset(PresetSlot slot) {
        var presets = fixedPresets(getUpscaleAlgorithm());
        if (slot.ordinal() < presets.size()) setUpscaleRatio(presets.get(slot.ordinal()).getUpscaleRatio());
    }

    private enum PresetSlot {
        FIRST, SECOND, THIRD, FOURTH, FIFTH, SIXTH, SEVENTH;

        private static final PresetSlot[] SLOTS = values();

        static PresetSlot at(int index) {
            return SLOTS[Math.min(index, SLOTS.length - 1)];
        }

        static Set<PresetSlot> allowed(int count) {
            return EnumSet.range(FIRST, at(Math.max(0, count - 1)));
        }
    }

    private static void pickOptiScalerDll() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            PointerBuffer patterns = stack.pointers(stack.UTF8("*.dll"));
            String selected = TinyFileDialogs.tinyfd_openFileDialog(
                    Component.translatable(SR + "file.dialog.select_optiscaler_dll").getString(),
                    getOptiScalerDllPath(), patterns, "DLL", false);
            if (selected != null) {
                setOptiScalerDllPath(selected);
                SPEC.save();
            }
        }
    }

    private enum Latency { NONE, NV_REFLEX }
    private enum FrameProvider { AUTO, DLSS }

    private enum Algorithm {
        NONE("none"), FSR1("fsr1"), FSR2("fsr2"), SGSR1("sgsr1"), SGSR2("sgsr2"), FSR("fsr"),
        FSR4_D3D12("fsr4_d3d12", true), XESS("xess"), DLSS("dlss"), DLSSRR("dlssrr"), ANIME4K("anime4k", true);

        private final String code;
        private final boolean experimental;

        Algorithm(String code) {
            this(code, false);
        }

        Algorithm(String code, boolean experimental) {
            this.code = code;
            this.experimental = experimental;
        }

        AlgorithmDescription<?> description() {
            return AlgorithmRegistry.getDescriptionByID(code);
        }

        Component displayName() {
            var description = description();
            return Component.literal(description == null ? name() : description.getBriefName());
        }

        static Algorithm forCode(String code) {
            for (Algorithm algorithm : values()) {
                if (algorithm.code.equals(code)) return algorithm;
            }
            return NONE;
        }
    }
}




