package net.kalob.Shoppery;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import java.util.Locale;

/** Chat text helpers. */
final class Text {

    static final String PREFIX = "<#f4a7b9><bold>Shoppery</bold></#f4a7b9> <dark_gray>»</dark_gray> ";
    private static final MiniMessage MM = MiniMessage.miniMessage();

    private Text() {}

    static Component mm(String miniMessage) {
        return MM.deserialize(miniMessage).decoration(TextDecoration.ITALIC, false);
    }

    /** Escapes player-typed text (shop names) so it can't inject formatting. */
    static String esc(String text) {
        return MM.escapeTags(text);
    }

    static String plain(Component component) {
        return component == null ? "" : PlainTextComponentSerializer.plainText().serialize(component);
    }

    /** "COOKED_SALMON" -> "Cooked Salmon" */
    static String itemName(String material) {
        StringBuilder out = new StringBuilder();
        for (String word : material.toLowerCase(Locale.ROOT).split("_")) {
            if (word.isEmpty()) continue;
            if (!out.isEmpty()) out.append(' ');
            out.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return out.toString();
    }
}
