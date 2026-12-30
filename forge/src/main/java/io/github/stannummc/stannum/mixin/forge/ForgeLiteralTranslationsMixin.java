package io.github.stannummc.stannum.mixin.forge;

import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraftforge.common.ForgeI18n;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.function.Consumer;

@Mixin(targets = "net.minecraftforge.internal.TextComponentMessageFormatHandler", remap = false)
abstract class ForgeLiteralTranslationsMixin {
    // Enhanced Boss Bars translates every candidate each frame. Keep the live lookup and the
    // original consumer, skipping only ExtendedMessageFormat on already resolved literal names.
    @Redirect(method = "handle(Lnet/minecraft/network/chat/contents/TranslatableContents;Ljava/util/function/Consumer;"
            + "[Ljava/lang/Object;Ljava/lang/String;)I", at = @At(value = "INVOKE",
            target = "Lnet/minecraftforge/common/ForgeI18n;parseFormat(Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;"),
            require = 0)
    private static String stannum$formatEntityName(String text, Object[] args, TranslatableContents contents,
            Consumer<FormattedText> output, Object[] originalArgs, String originalText) {
        if (args != null && args.length == 0 && text != null
                && contents != null && contents.getClass() == TranslatableContents.class) {
            String key = contents.m_237508_();
            if (key != null && key.startsWith("entity.") && text.indexOf('{') < 0 && text.indexOf('}') < 0
                    && text.indexOf('\'') < 0 && text.indexOf('%') < 0) return text;
        }
        return ForgeI18n.parseFormat(text, args);
    }
}
