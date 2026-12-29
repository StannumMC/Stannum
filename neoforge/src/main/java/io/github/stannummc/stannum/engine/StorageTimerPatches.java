package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageTimerPatches {
    private StorageTimerPatches() {}

    private static final String ENVIRONMENT = "dan200.computercraft.core.computer.Environment";
    private static final String OS = "dan200.computercraft.core.apis.OSAPI";
    private static final String DESC = "(Lit/unimi/dsi/fastutil/ints/Int2ObjectMap;)Lit/unimi/dsi/fastutil/objects/ObjectIterator;";

    static MixinModule module() {
        return MixinModule.forMod("computercraft_timers", "computercraft", "CC: Tweaked Timers", "computercraft")
                .anchors(ENVIRONMENT, OS)
                .optInServerPatch("TimerEntriesMixin", "stannum.computerTimers",
                        p -> fastIterator(p) && TIMERS.matches(p, ENVIRONMENT), n -> TIMERS.edit(n, true))
                .optInServerPatch("AlarmEntriesMixin", "stannum.computerAlarms",
                        p -> fastIterator(p) && ALARMS.matches(p, OS), n -> ALARMS.edit(n, true))
                .build();
    }

    private static boolean fastIterator(BytecodeProbe p) {
        return p.hasMethod("it.unimi.dsi.fastutil.ints.Int2ObjectMaps", "fastIterator", DESC);
    }

    static final Edit TIMERS = (target, apply) -> iterate(target, apply, false);
    static final Edit ALARMS = (target, apply) -> iterate(target, apply, true);

    private static boolean iterate(ClassNode target, boolean apply, boolean alarms) {
        var tick = method(target, alarms ? "update" : "tick", "()V");
        String field = alarms ? "alarms" : "timers";
        if (target.fields.stream().noneMatch(f -> field.equals(f.name)
                && "Lit/unimi/dsi/fastutil/ints/Int2ObjectMap;".equals(f.desc)
                && (f.access & (ACC_PRIVATE | ACC_FINAL | ACC_STATIC)) == (ACC_PRIVATE | ACC_FINAL))) return false;
        if (alarms ? !original(tick, "817dab2018b0964018027e8a", "8be07bc1b9461c8efb91652b")
                : !original(tick, "d5e76f943728e93da7b8c741")) return false;
        if (apply) {
            // The entry does not escape the current iteration. Keep monitor, queueEvent and
            // iterator.remove exactly where they were, even when callbacks re-enter.
            var code = BytecodeInstructions.of(tick).code();
            int get = alarms ? 45 : 7;
            tick.instructions.set(code[get], new MethodInsnNode(INVOKESTATIC,
                    "io/github/stannummc/stannum/compat/storage/TimerEntries", "iterate", DESC, false));
            tick.instructions.remove(code[get + 1]);
        }
        return true;
    }
}
