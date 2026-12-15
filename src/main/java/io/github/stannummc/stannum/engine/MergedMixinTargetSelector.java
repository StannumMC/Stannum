package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.injection.selectors.ElementNode;
import org.spongepowered.asm.mixin.injection.selectors.ISelectorContext;
import org.spongepowered.asm.mixin.injection.selectors.ITargetSelector;
import org.spongepowered.asm.mixin.injection.selectors.ITargetSelectorDynamic;
import org.spongepowered.asm.mixin.injection.selectors.InvalidSelectorException;
import org.spongepowered.asm.mixin.injection.selectors.MatchResult;
import org.spongepowered.asm.mixin.injection.selectors.TargetSelector;
import org.spongepowered.asm.service.MixinService;
import org.spongepowered.asm.service.ServiceNotAvailableError;
import org.spongepowered.asm.util.logging.MessageRouter;

import javax.annotation.processing.Messager;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Engine-level SpongePowered Mixin dynamic target selector {@code @stannum:merged(<mixinDotName>#<methodName><desc>)}.
 *
 * <p>When multiple mods ({@code LionfishAPI}, {@code RevelationFix}, {@code Relics}) merge {@code @ModifyVariable}
 * handlers named {@code fluidCollision} onto {@code Entity}, Mixin renames them to
 * {@code localvar$<classUID><methodUID>$fluidCollision} and annotates each merged {@link MethodNode} with
 * {@code @MixinMerged(mixin = "<ownerMixinClass>")}. Built-in regex {@code MemberMatcher} has
 * {@code getMaxMatchCount() == Integer.MAX_VALUE}, which {@code InjectionInfo.findRootTargets} filters out whenever
 * {@code @MixinMerged} is present ({@code maxCount <= 1 || ... && !isMixinMethod}). Returning
 * {@code getMaxMatchCount() == 1} and checking {@code @MixinMerged(mixin)} selects strictly the single method merged
 * by the specified upstream Mixin class with zero optional-mod classloading.
 */
@ITargetSelectorDynamic.SelectorId(namespace = "stannum", value = "merged")
public final class MergedMixinTargetSelector implements ITargetSelectorDynamic {
    private static final AtomicBoolean REGISTERED = new AtomicBoolean(false);

    private final String rawInput;
    private final String expectedMixinClass;
    private final String expectedOriginalName;
    private final String expectedSuffix;
    private final String expectedDesc;
    private final InvalidSelectorException parseError;

    private MergedMixinTargetSelector(String rawInput, String expectedMixinClass,
                                      String expectedOriginalName, String expectedDesc,
                                      InvalidSelectorException parseError) {
        this.rawInput = rawInput;
        this.expectedMixinClass = expectedMixinClass;
        this.expectedOriginalName = expectedOriginalName;
        this.expectedSuffix = expectedOriginalName != null ? "$" + expectedOriginalName : null;
        this.expectedDesc = expectedDesc;
        this.parseError = parseError;
    }

    public static void ensureRegistered() {
        if (REGISTERED.compareAndSet(false, true)) {
            if (isMixinHostInitialized()) {
                try {
                    TargetSelector.register(MergedMixinTargetSelector.class, "stannum");
                    return;
                } catch (ServiceNotAvailableError | LinkageError ignored) {
                }
            }
            Messager noop = (Messager) Proxy.newProxyInstance(
                    Messager.class.getClassLoader(),
                    new Class<?>[]{Messager.class},
                    (proxy, method, args) -> null);
            MessageRouter.setMessager(noop);
            try {
                TargetSelector.register(MergedMixinTargetSelector.class, "stannum");
            } finally {
                MessageRouter.setMessager(null);
            }
        }
    }

    private static boolean isMixinHostInitialized() {
        try {
            Field f = MixinService.class.getDeclaredField("instance");
            f.setAccessible(true);
            Object svc = f.get(null);
            if (svc == null) {
                return false;
            }
            Field serviceField = svc.getClass().getDeclaredField("service");
            serviceField.setAccessible(true);
            return serviceField.get(svc) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static ITargetSelectorDynamic parse(String input, ISelectorContext context) {
        String trimmed = input == null ? "" : input.trim();
        int hashIdx = trimmed.indexOf('#');
        int parenIdx = trimmed.indexOf('(', hashIdx + 1);
        if (hashIdx <= 0 || parenIdx <= hashIdx + 1) {
            return new MergedMixinTargetSelector(trimmed, null, null, null,
                    new InvalidSelectorException(
                            "Expected <mixinClass>#<methodName><methodDesc> in @stannum:merged, got: " + input));
        }
        String mixinClass = trimmed.substring(0, hashIdx).trim().replace('/', '.');
        String methodName = trimmed.substring(hashIdx + 1, parenIdx).trim();
        String methodDesc = trimmed.substring(parenIdx).trim();
        return new MergedMixinTargetSelector(trimmed, mixinClass, methodName, methodDesc, null);
    }

    @Override
    public ITargetSelector next() {
        return null;
    }

    @Override
    public ITargetSelector configure(Configure request, String... args) {
        request.checkArgs(args);
        return this;
    }

    @Override
    public ITargetSelector validate() throws InvalidSelectorException {
        if (this.parseError != null) {
            throw this.parseError;
        }
        return this;
    }

    @Override
    public ITargetSelector attach(ISelectorContext context) throws InvalidSelectorException {
        return this;
    }

    @Override
    public int getMinMatchCount() {
        return 0;
    }

    @Override
    public int getMaxMatchCount() {
        return 1;
    }

    @Override
    public <TNode> MatchResult match(ElementNode<TNode> node) {
        if (node == null || this.parseError != null) {
            return MatchResult.NONE;
        }
        MethodNode method = node.getMethod();
        if (method == null || !this.expectedDesc.equals(method.desc) || method.name == null) {
            return MatchResult.NONE;
        }
        boolean exactOrPrefixedName = method.name.equals(this.expectedOriginalName)
                || (method.name.endsWith(this.expectedSuffix) && method.name.indexOf('$') > 0);
        if (!exactOrPrefixedName) {
            return MatchResult.NONE;
        }
        if (this.expectedMixinClass.equals(BytecodeInstructions.mergedOwner(method))) {
            return MatchResult.EXACT_MATCH;
        }
        return MatchResult.NONE;
    }

    @Override
    public String toString() {
        return "@stannum:merged(" + this.rawInput + ")";
    }
}
