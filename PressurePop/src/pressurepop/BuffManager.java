package pressurepop;

import java.util.HashMap;
import java.util.Map;

/**
 * Manages active timed buffs (2x score, 3x score, timer freeze).
 * Each buff stores the time it expires (System.currentTimeMillis).
 */
public class BuffManager {

    // buff name → expiry timestamp in ms
    private final Map<String, Long> buffs = new HashMap<>();

    public void activate(String name, int durationMs) {
        buffs.put(name, System.currentTimeMillis() + durationMs);
    }

    public boolean isActive(String name) {
        Long expiry = buffs.get(name);
        if (expiry == null)
            return false;
        if (System.currentTimeMillis() >= expiry) {
            buffs.remove(name); // lazy expiry
            return false;
        }
        return true;
    }

    /** Returns remaining ms for a buff, or 0 if inactive. */
    public long remaining(String name) {
        Long expiry = buffs.get(name);
        if (expiry == null)
            return 0;
        long r = expiry - System.currentTimeMillis();
        return Math.max(0, r);
    }

    public void clear() {
        buffs.clear();
    }

    public boolean hasScoreMult() {
        return isActive("2x") || isActive("3x");
    }

    public int scoreMult() {
        if (isActive("3x"))
            return 3;
        if (isActive("2x"))
            return 2;
        return 1;
    }

    public boolean timerFrozen() {
        return isActive("pause");
    }

    /** Returns a short display string for active buffs, e.g. "2x ⏸" */
    public String statusText() {
        StringBuilder sb = new StringBuilder();
        if (isActive("3x"))
            sb.append("3x ");
        else if (isActive("2x"))
            sb.append("2x ");
        if (isActive("pause"))
            sb.append("⏸ ");
        return sb.toString().trim();
    }
}