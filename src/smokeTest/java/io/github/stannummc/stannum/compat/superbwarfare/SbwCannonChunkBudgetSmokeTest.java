package io.github.stannummc.stannum.compat.superbwarfare;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;

import java.util.ArrayList;
import java.util.List;

public final class SbwCannonChunkBudgetSmokeTest {
    public static void main(String[] args) {
        List<String> visited = new ArrayList<>();
        var stalled = SbwCannonChunkBudget.visitPath(15.5, 15.5, 35, 34, (x, z, destination) -> {
            visited.add(x + "," + z + (destination ? "*" : ""));
            return x == 0;
        });
        check(stalled == SbwCannonChunkBudget.Result.WAITING
                        && visited.equals(List.of("0,0", "1,0", "1,1", "2,1", "2,2*")),
                "Diagonal flight must prepare intervening chunks and the destination");

        visited.clear();
        var ready = SbwCannonChunkBudget.visitPath(0, -0.25, -33, -0.25, (x, z, destination) -> {
            visited.add(x + "," + z + (destination ? "*" : ""));
            return true;
        });
        check(ready == SbwCannonChunkBudget.Result.READY
                        && visited.equals(List.of("0,-1", "-1,-1", "-2,-1", "-3,-1*")),
                "Negative coordinates and exact chunk boundaries must stay ordered");
        check(SbwCannonChunkBudget.visitPath(1, 1, 1.5, 1.5, (x, z, destination) -> destination)
                        == SbwCannonChunkBudget.Result.READY,
                "Warm paths in the current chunk must continue immediately");
        check(SbwCannonChunkBudget.visitPath(0, 0, 400, 400, (x, z, destination) -> {
            throw new AssertionError("Oversized velocity must leave the upstream path in control");
        }) == SbwCannonChunkBudget.Result.UNSUPPORTED, "Oversized path guard");

        SbwCannonChunkBudget.Budget budget = new SbwCannonChunkBudget.Budget();
        check(budget.admit(10, 1) && !budget.admit(10, 1) && budget.admit(10, 2)
                        && !budget.admit(10, 3),
                "Deduplication and per-tick cap");
        check(budget.admit(11, 3) && !budget.admit(11, 1), "Next tick replenishes the admission budget");
        check(budget.admit(26, 1) && !budget.admit(26, 1), "A waiting shell can renew its current ticket");
        check(budget.admit(31, 2), "Expired tickets must leave the active ledger");
        var burst = new SbwCannonChunkBudget.Budget();
        for (int i = 0; i < 24; i++) {
            check(burst.admit(i / 2, i), "Admission should use remaining capacity");
        }
        check(!burst.admit(12, 30) && burst.admit(21, 30), "Concurrent cap and expiration");
        checkBothHooksAreWoven();
        System.out.println("PASS: cannon path stepping, ticket admission, and both transformed hooks.");
    }

    private static void checkBothHooksAreWoven() {
        String root = "com/atsuishio/superbwarfare/entity/projectile/";
        ClassNode nativeOwner = new ClassNode();
        nativeOwner.name = root + "FastThrowableProjectile";
        ClassNode shellOwner = new ClassNode();
        shellOwner.name = root + "CannonShellEntity";
        shellOwner.superName = nativeOwner.name;

        MethodNode nativeTick = tickMethod(nativeOwner);
        MethodNode shellTick = tickMethod(shellOwner);
        MethodNode shellHandler = addHandler(shellOwner, "handler$abc001$" + SbwCannonHooks.SHELL_HANDLER,
                SbwCannonHooks.SHELL_HANDLER_DESC, SbwCannonHooks.SHELL_MIXIN);
        MethodNode ticketHandler = addHandler(nativeOwner, "redirect$abc002$" + SbwCannonHooks.TICKET_HANDLER,
                SbwCannonHooks.TICKET_HANDLER_DESC, "example.UnrelatedMixin");
        shellTick.instructions.add(call(shellOwner, shellHandler));
        shellTick.instructions.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, nativeOwner.name, "m_8119_", "()V", false));
        nativeTick.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, nativeOwner.name,
                "forceLoadChunk", "()Z", false));

        SbwCannonHooks.confirm(SbwCannonHooks.SHELL_MIXIN, shellOwner);
        SbwCannonHooks.confirm(SbwCannonHooks.TICKET_MIXIN, nativeOwner);
        check(!SbwCannonHooks.ready(), "An unredirected native call must leave upstream active");

        nativeTick.instructions.set(nativeTick.instructions.getFirst(), call(nativeOwner, ticketHandler));
        SbwCannonHooks.confirm(SbwCannonHooks.TICKET_MIXIN, nativeOwner);
        check(!SbwCannonHooks.ready(), "A similarly named foreign handler must not arm the ticket hook");

        ticketHandler.visibleAnnotations.get(0).values.set(1, SbwCannonHooks.TICKET_MIXIN);
        SbwCannonHooks.confirm(SbwCannonHooks.TICKET_MIXIN, nativeOwner);
        check(SbwCannonHooks.ready(), "Both calls are present in their correct tick methods");

        nativeTick.instructions.add(call(nativeOwner, ticketHandler));
        SbwCannonHooks.confirm(SbwCannonHooks.TICKET_MIXIN, nativeOwner);
        check(!SbwCannonHooks.ready(), "Ambiguous redirect calls must leave upstream active");

        nativeTick.instructions.remove(nativeTick.instructions.getLast());
        SbwCannonHooks.confirm(SbwCannonHooks.TICKET_MIXIN, nativeOwner);
        shellTick.instructions.remove(shellTick.instructions.getFirst());
        shellTick.instructions.add(call(shellOwner, shellHandler));
        SbwCannonHooks.confirm(SbwCannonHooks.SHELL_MIXIN, shellOwner);
        check(!SbwCannonHooks.ready(), "The shell guard must run before the parent tick");
    }

    private static MethodNode tickMethod(ClassNode owner) {
        MethodNode tick = new MethodNode(Opcodes.ACC_PUBLIC, "m_8119_", "()V", null, null);
        owner.methods.add(tick);
        return tick;
    }

    private static MethodNode addHandler(ClassNode owner, String handlerName, String descriptor, String mixin) {
        MethodNode handler = new MethodNode(Opcodes.ACC_PRIVATE, handlerName, descriptor, null, null);
        AnnotationNode merged = new AnnotationNode(org.objectweb.asm.Type.getDescriptor(MixinMerged.class));
        merged.visit("mixin", mixin);
        handler.visibleAnnotations = List.of(merged);
        owner.methods.add(handler);
        return handler;
    }

    private static MethodInsnNode call(ClassNode owner, MethodNode handler) {
        return new MethodInsnNode(Opcodes.INVOKESPECIAL, owner.name, handler.name, handler.desc, false);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
