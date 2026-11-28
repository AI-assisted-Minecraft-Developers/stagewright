package net.magicterra.stagewright.mixin.client;

import net.magicterra.stagewright.client.TutorialToastText;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.toasts.TutorialToast;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A tutorial toast's text, for {@code mc.test.toasts}. The toast keeps only its title and message wrapped together into
 * lines, which no longer tell one from the other, so both are kept here as the constructor receives them.
 */
@Mixin(TutorialToast.class)
public abstract class TutorialToastMixin implements TutorialToastText {

    @Unique
    private Component stagewright$title;

    @Unique
    private Component stagewright$message;

    /** The other constructor delegates to this one, so every toast passes here. */
    @Inject(
            method = "<init>(Lnet/minecraft/client/gui/Font;"
                    + "Lnet/minecraft/client/gui/components/toasts/TutorialToast$Icons;"
                    + "Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/Component;ZI)V",
            at = @At("RETURN"))
    // Mixin calls this handler by its annotation, and the parameters are the signature Mixin requires.
    @SuppressWarnings({"PMD.UnusedPrivateMethod", "PMD.UnusedFormalParameter"})
    private void stagewright$keepText(
            Font font,
            TutorialToast.Icons icon,
            Component title,
            Component message,
            boolean progressable,
            int timeToDisplayMs,
            CallbackInfo ci) {
        stagewright$title = title;
        stagewright$message = message;
    }

    @Override
    public Component stagewrightTitle() {
        return stagewright$title;
    }

    @Override
    public Component stagewrightMessage() {
        return stagewright$message;
    }
}
