package io.github.itskorvael.exilebounty.bounty;

import io.github.itskorvael.exilebounty.storage.Storage;
import org.jspecify.annotations.Nullable;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What happened to every attempted claim, and who connects from where, for the anti-abuse rules and for staff. Payouts of the
 * last 30 days are kept in memory so the rules see a claim the moment it is paid. Addresses are stored only as salted hashes:
 * enough to see that two accounts share a connection, not to read the address.
 */
public final class ClaimLog {

    /** One line of the log. */
    public record Entry(long id, long ts, UUID hunter, UUID target, long bountyId, String outcome, String detail) {
    }

    private record Paid(UUID hunter, UUID target, long ts) {
    }

    private static final long KEEP_PAID = 30L * 24 * 3_600_000L;
    private static final int KEEP_ROWS = 3000;

    private final Storage storage;
    private final String salt;
    private final Map<UUID, String> addresses = new HashMap<>();
    private final List<Paid> paid = new ArrayList<>();
    private int sincePrune;

    public ClaimLog(Storage storage) {
        this.storage = storage;
        this.salt = storage.getValue("address-salt").orElseGet(() -> {
            String made = UUID.randomUUID().toString();
            storage.setValue("address-salt", made);
            return made;
        });
        for (var row : storage.query("SELECT player, ip_hash FROM player_ips", rs -> Map.entry(rs.getString(1), rs.getString(2)))) {
            addresses.put(UUID.fromString(row.getKey()), row.getValue());
        }
        long cutoff = System.currentTimeMillis() - KEEP_PAID;
        paid.addAll(storage.query("SELECT hunter, target, ts FROM claim_log WHERE outcome = 'PAID' AND ts > ? ORDER BY ts",
                rs -> new Paid(UUID.fromString(rs.getString(1)), UUID.fromString(rs.getString(2)), rs.getLong(3)), cutoff));
    }

    // ── connections ────────────────────────────────────────────────────────

    /** A salted hash of an address (stable on this server, meaningless anywhere else). */
    public String hash(InetAddress address) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest((salt + address.getHostAddress()).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 12);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Remembers where a player last connected from. */
    public void seen(UUID player, @Nullable InetAddress address) {
        if (address == null) {
            return;
        }
        String hash = hash(address);
        if (!hash.equals(addresses.put(player, hash))) {
            storage.update("INSERT OR REPLACE INTO player_ips(player, ip_hash, seen_at) VALUES(?, ?, ?)", player.toString(), hash, System.currentTimeMillis());
        }
    }

    public @Nullable String addressOf(UUID player) {
        return addresses.get(player);
    }

    // ── payouts, for the rules ─────────────────────────────────────────────

    /** How many bounties {@code hunter} has been paid on {@code target} since {@code since}. */
    public int paid(UUID hunter, UUID target, long since) {
        int count = 0;
        for (Paid p : paid) {
            if (p.ts() >= since && p.hunter().equals(hunter) && p.target().equals(target)) {
                count++;
            }
        }
        return count;
    }

    /** How many bounties {@code hunter} has been paid since {@code since}, on anyone. */
    public int paidBy(UUID hunter, long since) {
        int count = 0;
        for (Paid p : paid) {
            if (p.ts() >= since && p.hunter().equals(hunter)) {
                count++;
            }
        }
        return count;
    }

    // ── the log ────────────────────────────────────────────────────────────

    /** Writes a line. {@code outcome} is {@code PAID} or {@code DENIED}; {@code detail} says why. */
    public void record(UUID hunter, UUID target, long bountyId, String outcome, String detail) {
        long now = System.currentTimeMillis();
        storage.update("INSERT INTO claim_log(ts, hunter, target, bounty_id, outcome, detail) VALUES(?, ?, ?, ?, ?, ?)",
                now, hunter.toString(), target.toString(), bountyId, outcome, detail);
        if (outcome.equals("PAID")) {
            paid.add(new Paid(hunter, target, now));
            paid.removeIf(p -> p.ts() < now - KEEP_PAID);
        }
        if (++sincePrune >= 100) {
            sincePrune = 0;
            storage.update("DELETE FROM claim_log WHERE id NOT IN (SELECT id FROM claim_log ORDER BY id DESC LIMIT ?)", KEEP_ROWS);
        }
    }

    /** Newest first; {@code who} limits it to lines where that player was the hunter or the target. */
    public List<Entry> recent(@Nullable UUID who, int limit, int offset) {
        String where = who == null ? "" : " WHERE hunter = ? OR target = ?";
        Object[] args = who == null ? new Object[]{limit, offset} : new Object[]{who.toString(), who.toString(), limit, offset};
        return storage.query("SELECT id, ts, hunter, target, bounty_id, outcome, detail FROM claim_log" + where + " ORDER BY id DESC LIMIT ? OFFSET ?",
                rs -> new Entry(rs.getLong(1), rs.getLong(2), UUID.fromString(rs.getString(3)), UUID.fromString(rs.getString(4)),
                        rs.getLong(5), rs.getString(6), rs.getString(7)), args);
    }

    public int count(@Nullable UUID who) {
        return who == null
                ? storage.query("SELECT COUNT(*) FROM claim_log", rs -> rs.getInt(1)).stream().findFirst().orElse(0)
                : storage.query("SELECT COUNT(*) FROM claim_log WHERE hunter = ? OR target = ?", rs -> rs.getInt(1), who.toString(), who.toString())
                        .stream().findFirst().orElse(0);
    }
}
