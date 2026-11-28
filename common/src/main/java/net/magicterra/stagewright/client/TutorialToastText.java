package net.magicterra.stagewright.client;

import net.minecraft.network.chat.Component;

/**
 * A tutorial toast's text, which {@code TutorialToastMixin} adds to every tutorial toast. Outside the mixin package, as
 * an interface a mixin adds must be loadable on its own.
 */
public interface TutorialToastText {

    /** Its title. */
    Component stagewrightTitle();

    /** Its message; null when it has none. */
    Component stagewrightMessage();
}
