package com.xj.winemu.sidebar;

import java.text.Normalizer;
import java.util.Comparator;
import java.util.Locale;
import java.util.regex.Pattern;

final class SuperSteamLibraryOrder {
    enum Mode {
        NEWEST("Date added · Newest first"),
        OLDEST("Date added · Oldest first"),
        A_TO_Z("Title · A–Z"),
        Z_TO_A("Title · Z–A");

        final String label;

        Mode(String label) {
            this.label = label;
        }

        boolean alphabetical() {
            return this == A_TO_Z || this == Z_TO_A;
        }
    }

    private static final Pattern ACCENTS = Pattern.compile("\\p{M}+");

    static final class Game {
        final Object item;
        final String title;
        final char section;
        final long added;

        Game(Object item, String name, long added) {
            this.item = item;
            this.title = ACCENTS.matcher(Normalizer.normalize(name.trim(), Normalizer.Form.NFKD))
                .replaceAll("").toUpperCase(Locale.ROOT);
            char first = title.isEmpty() ? '#' : title.charAt(0);
            this.section = first >= 'A' && first <= 'Z' ? first : '#';
            this.added = added;
        }
    }

    static Comparator<Game> comparator(Mode mode) {
        Comparator<Game> title = Comparator
            .comparingInt((Game game) -> game.section == '#' ? '[' : game.section)
            .thenComparing(game -> game.title);
        switch (mode) {
            case A_TO_Z: return title;
            case Z_TO_A: return Comparator.comparing((Game game) -> game.section == '#')
                .thenComparing(title.reversed());
            case OLDEST: return Comparator
                .comparingLong((Game game) -> game.added == 0 ? Long.MAX_VALUE : game.added);
            default: return Comparator.<Game>comparingLong(game -> game.added).reversed();
        }
    }
}
