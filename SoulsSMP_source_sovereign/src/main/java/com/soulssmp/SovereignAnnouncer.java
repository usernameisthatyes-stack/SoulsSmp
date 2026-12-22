package com.soulssmp;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.title.TitlePart;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The Sovereign's spoken messages. They are never chat: only players within 10 blocks of the Sovereign receive a large
 * centred title in the resource pack's serif font, typed out one character at a time with a sound per character.
 *
 * Layout: titles are centred by the client from the total width of the line, so every frame renders the FULL line width
 * (the not-yet-typed part is replaced by an invisible spacer of the same width). The text therefore never drifts while it
 * is typed. Shaking is a few pixels of spacer in front, taken back at the end. The glow is the same text drawn one pixel
 * lower in a dark colour (font soulssmp:sovereign_glow), and the Anger circle is a bitmap glyph drawn behind the text.
 * Everything uses the fonts in the pack: sovereign, sovereign_glow, sovereign_bg and sovereign_space.
 */
final class SovereignAnnouncer {
    private static final Key MAIN = Key.key("soulssmp", "sovereign");
    private static final Key GLOW = Key.key("soulssmp", "sovereign_glow");
    private static final Key BG = Key.key("soulssmp", "sovereign_bg");
    private static final Key SPACE = Key.key("soulssmp", "sovereign_space");
    private static final int BG_ADVANCE = 65;                      // the 64 px circle glyph plus the one pixel vanilla adds
    private static final String BG_GLYPH = "\uE300";

    private static final class Run {
        final UUID owner;
        final long id;
        final boolean anger;
        final List<String> chunks;
        int chunk = -1, visible, wait, hold;
        boolean holding;
        String line = "";
        final Set<UUID> recipients = new HashSet<>();
        BukkitRunnable task;
        Run(UUID owner, long id, boolean anger, List<String> chunks) { this.owner = owner; this.id = id; this.anger = anger; this.chunks = chunks; }
    }

    private final SoulsPlugin plugin;
    private final Map<Character, Integer> widths = new HashMap<>();
    private final Map<UUID, Run> runs = new HashMap<>();
    private final Map<UUID, Long> claims = new HashMap<>();            // recipient -> the run that currently owns their screen
    private long nextId;

    SovereignAnnouncer(SoulsPlugin plugin) {
        this.plugin = plugin;
        try (var in = plugin.getResource("sovereign_font_widths.json")) {
            if (in != null) {
                JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                o.entrySet().forEach(e -> widths.put(e.getKey().charAt(0), e.getValue().getAsInt()));
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Could not read sovereign_font_widths.json: " + e);
        }
        if (widths.isEmpty()) plugin.getLogger().warning("Sovereign font widths are missing; announcements will be laid out with an estimate.");
    }

    private double cfg(String path, double def) { return plugin.getConfig().getDouble("sovereign.announcement." + path, def); }

    private int width(char c) { return widths.getOrDefault(c, 6); }

    private int width(String s) {
        int w = 0;
        for (int i = 0; i < s.length(); i++) w += width(s.charAt(i));
        return w;
    }

    // ---------------------------------------------------------------- text preparation

    /** Upper-cases, replaces anything the font cannot draw and collapses whitespace. Returns "" when nothing is left. */
    String clean(String raw) {
        String s = raw.replace('\u2019', '\'').replace('\u2018', '\'').replace('\u201C', '"').replace('\u201D', '"')
                .replaceAll("\\s+", " ").trim().toUpperCase(Locale.ROOT);
        int max = (int) cfg("max-length", 160);
        if (s.length() > max) s = s.substring(0, max).trim();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == ' ' || widths.containsKey(c) || widths.isEmpty()) sb.append(c);
            else if (Character.isLetterOrDigit(c)) sb.append('?');       // accents and other scripts the font does not have
        }
        return sb.toString().replaceAll(" +", " ").trim();
    }

    private List<String> chunk(String s) {
        int limit = Math.max(8, (int) cfg("max-line", 16));
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String word : s.split(" ")) {
            while (word.length() > limit) {
                if (cur.length() > 0) { out.add(cur.toString()); cur.setLength(0); }
                out.add(word.substring(0, limit));
                word = word.substring(limit);
            }
            if (cur.length() > 0 && cur.length() + 1 + word.length() > limit) { out.add(cur.toString()); cur.setLength(0); }
            if (cur.length() > 0) cur.append(' ');
            cur.append(word);
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    // ---------------------------------------------------------------- rendering

    private static String spacer(int px) {
        if (px == 0) return "";
        int base = px < 0 ? 0xE010 : 0xE000, n = Math.abs(px);
        StringBuilder sb = new StringBuilder();
        while (n >= 256) { sb.append((char) (base + 7)).append((char) (base + 7)); n -= 256; }
        for (int k = 0; k < 8; k++) if ((n >> k & 1) == 1) sb.append((char) (base + k));
        return sb.toString();
    }

    private static Component gap(int px) { return Component.text(spacer(px)).font(SPACE); }

    /** One frame: the typed part is visible, the rest is empty space of the same width, so the line never moves. */
    Component render(String full, int visible, boolean anger, int jitter) {
        String typed = full.substring(0, Math.min(visible, full.length()));
        int total = width(full), done = width(typed);
        TextColor main = anger ? TextColor.color(0xDC143C) : TextColor.color(0xD9B8FF);
        TextColor glow = anger ? TextColor.color(0x3A0008) : TextColor.color(0x7A55C8);
        TextComponent.Builder b = Component.text();
        b.append(gap(jitter));
        if (anger) {
            int left = (total - BG_ADVANCE) / 2;
            b.append(gap(left)).append(Component.text(BG_GLYPH).font(BG).color(TextColor.color(0xFFFFFF))).append(gap(-(left + BG_ADVANCE)));
        }
        b.append(gap(1)).append(Component.text(typed).font(GLOW).color(glow)).append(gap(-1 - done));
        b.append(Component.text(typed).font(MAIN).color(main));
        b.append(gap(total - done));
        b.append(gap(-jitter));
        return b.build();
    }

    // ---------------------------------------------------------------- running an announcement

    /** Starts (or replaces) the Sovereign's announcement. Returns false when there was nothing to say. */
    boolean announce(Player sovereign, String raw, boolean anger) {
        String text = clean(raw);
        if (text.isEmpty()) return false;
        cancelRun(sovereign.getUniqueId(), false);                 // a newer announcement safely replaces the old animation
        Run run = new Run(sovereign.getUniqueId(), ++nextId, anger, chunk(text));
        runs.put(run.owner, run);
        run.task = new BukkitRunnable() {
            @Override public void run() { step(run); }
        };
        run.task.runTaskTimer(plugin, 1L, 1L);
        return true;
    }

    /** Stops the owner's announcement and clears the screens it was using. */
    void cancel(UUID owner) { cancelRun(owner, true); }

    private void cancelRun(UUID owner, boolean clearScreens) {
        Run run = runs.remove(owner);
        if (run == null) return;
        run.task.cancel();
        for (UUID rid : run.recipients) {
            if (claims.get(rid) != null && claims.get(rid) == run.id) {
                claims.remove(rid);
                Player r = Bukkit.getPlayer(rid);
                if (clearScreens && r != null) r.clearTitle();
            }
        }
    }

    void shutdown() {
        for (UUID id : new ArrayList<>(runs.keySet())) cancel(id);
        claims.clear();
    }

    private void step(Run run) {
        Player owner = Bukkit.getPlayer(run.owner);
        if (owner == null || !owner.isOnline() || !plugin.sovereign.isSovereign(owner)) { cancelRun(run.owner, true); return; }
        Location origin = owner.getLocation();

        if (run.chunk < 0 || (run.holding && run.hold <= 0)) {
            if (run.chunk + 1 >= run.chunks.size()) {
                if (run.chunk >= 0) {
                    send(run, origin, run.line.length(), 0, false);          // final clean frame, then the client fades it out by itself
                    long end = Math.round(cfg("stay-ticks", 30) + cfg("fade-ticks", 20)) + 2;
                    run.holding = false;
                    run.task.cancel();
                    Bukkit.getScheduler().runTaskLater(plugin, () -> { if (runs.get(run.owner) == run) cancelRun(run.owner, false); }, end);
                    return;
                }
            }
            beginChunk(run, owner, origin);
        }
        if (run.holding) {
            run.hold--;
            if (run.hold % 3 == 0 && run.hold > 4) send(run, origin, run.line.length(), jitter(run), false);
            return;
        }
        if (run.wait > 0) { run.wait--; return; }

        char last = run.line.charAt(run.visible);
        run.visible++;
        while (run.visible < run.line.length() && run.line.charAt(run.visible) == ' ') run.visible++;
        send(run, origin, run.visible, jitter(run), last != ' ');
        int pause = switch (last) {
            case '.', '!', '?' -> (int) cfg("pause-sentence-ticks", 8);
            case ',', ';', ':', '-' -> (int) cfg("pause-comma-ticks", 4);
            default -> 0;
        };
        run.wait = Math.max(0, (int) Math.round(cfg("ticks-per-char", 2)) - 1) + pause;
        if (run.visible >= run.line.length()) {
            run.holding = true;
            run.hold = (int) cfg("hold-ticks", 40) + run.line.length();
        }
    }

    private void beginChunk(Run run, Player owner, Location origin) {
        run.chunk++;
        run.line = run.chunks.get(run.chunk);
        run.visible = 0;
        run.wait = 0;
        run.holding = false;
        // Recipients are fixed for the chunk: everybody within 10 blocks of the Sovereign right now.
        double radius = cfg("radius", 10);
        run.recipients.clear();
        for (Player p : origin.getWorld().getPlayers()) {
            if (p.getLocation().distanceSquared(origin) <= radius * radius) { run.recipients.add(p.getUniqueId()); claims.put(p.getUniqueId(), run.id); }
        }
        Title.Times times = Title.Times.times(Duration.ZERO, Duration.ofMillis(Math.round(cfg("stay-ticks", 30) * 50)), Duration.ofMillis(Math.round(cfg("fade-ticks", 20) * 50)));
        for (UUID id : run.recipients) {
            Player r = Bukkit.getPlayer(id);
            if (r != null) r.sendTitlePart(TitlePart.TIMES, times);
        }
    }

    private int jitter(Run run) {
        int amp = run.anger ? (int) cfg("shake-anger", 2) : (int) cfg("shake-normal", 1);
        return amp <= 0 ? 0 : ThreadLocalRandom.current().nextInt(-amp, amp + 1);
    }

    /** One title packet per recipient (plus the character sound when there is one). Recipients owned by a newer run are skipped. */
    private void send(Run run, Location origin, int visible, int jitter, boolean sound) {
        Component frame = render(run.line, visible, run.anger, jitter);
        String key = run.anger ? "soulssmp:sovereign.type_anger" : "soulssmp:sovereign.type_normal";
        float volume = (float) cfg("volume", 0.7);
        float pitch = run.anger ? 0.85f + ThreadLocalRandom.current().nextFloat() * 0.1f : 1.25f + ThreadLocalRandom.current().nextFloat() * 0.2f;
        for (UUID id : run.recipients) {
            Long owner = claims.get(id);
            if (owner == null || owner != run.id) continue;
            Player r = Bukkit.getPlayer(id);
            if (r == null || !r.isOnline()) continue;
            r.sendTitlePart(TitlePart.TITLE, frame);
            if (sound) r.playSound(origin, key, SoundCategory.PLAYERS, volume, pitch);
        }
    }
}
