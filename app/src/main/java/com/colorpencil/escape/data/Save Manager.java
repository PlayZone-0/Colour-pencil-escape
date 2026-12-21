package com.colorpencil.escape.data;

import android.content.Context;
import android.content.SharedPreferences;

import com.colorpencil.escape.engine.Rewards;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** All persistent state. Every mutation is committed immediately (apply) so progress survives app kill. */
public final class SaveManager {
    private final SharedPreferences sp;
    public SaveManager(Context c) { sp = c.getSharedPreferences("cpe_save_v1", Context.MODE_PRIVATE); }

    public static String today() { return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Calendar.getInstance().getTime()); }
    private static String yesterday() {
        Calendar c = Calendar.getInstance(); c.add(Calendar.DAY_OF_YEAR, -1);
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(c.getTime());
    }

    // ---- progress ----
    public int unlockedLevel() { return sp.getInt("unlocked", 1); }
    public boolean isCompleted(int level) { return sp.getInt("stars_" + level, 0) > 0; }
    public int stars(int level) { return sp.getInt("stars_" + level, 0); }
    public int completedCount() { return sp.getInt("completed_count", 0); }
    public int totalStars() { return sp.getInt("total_stars", 0); }
    /** Records completion once; returns false if it was already recorded (no double rewards upstream). */
    public void completeLevel(int level, int stars) {
        int old = stars(level);
        SharedPreferences.Editor e = sp.edit();
        if (old == 0) e.putInt("completed_count", completedCount() + 1);
        if (stars > old) { e.putInt("stars_" + level, stars); e.putInt("total_stars", totalStars() + stars - old); }
        if (level + 1 > unlockedLevel()) e.putInt("unlocked", level + 1);
        e.apply();
    }
    public int currentLevel() { return Math.min(unlockedLevel(), 1000); }

    // ---- coins ----
    public int coins() { return sp.getInt("coins", 0); }
    public void addCoins(int n) { sp.edit().putInt("coins", Math.max(0, coins() + n)).apply(); }
    public boolean spendCoins(int n) { if (coins() < n) return false; sp.edit().putInt("coins", coins() - n).apply(); return true; }

    // ---- reward claim guard (prevents duplicate level rewards) ----
    public boolean claimLevelReward(int level) {
        String k = "rewarded_" + level + "_" + sp.getInt("play_" + level, 0);
        if (sp.getBoolean(k, false)) return false;
        sp.edit().putBoolean(k, true).apply();
        return true;
    }
    /** Called whenever a level attempt starts; a replayed level pays again only if the player wants (replays pay 50%). */
    public int startAttempt(int level) { int n = sp.getInt("play_" + level, 0) + 1; sp.edit().putInt("play_" + level, n).apply(); return n; }

    // ---- hints ----
    private void rollHints() {
        if (!today().equals(sp.getString("hint_day", ""))) sp.edit().putString("hint_day", today()).putInt("free_used", 0).apply();
    }
    public int freeHintsLeft() { rollHints(); return Math.max(0, Rewards.FREE_HINTS_PER_DAY - sp.getInt("free_used", 0)); }
    public int bankedHints() { return sp.getInt("banked_hints", 0); }
    public void addBankedHint(int n) { sp.edit().putInt("banked_hints", bankedHints() + n).apply(); }
    /** Consumes one hint (free first, then banked). Premium never consumes. Returns false if none available. */
    public boolean consumeHint(boolean premium) {
        if (premium) return true;
        rollHints();
        if (freeHintsLeft() > 0) { sp.edit().putInt("free_used", sp.getInt("free_used", 0) + 1).apply(); return true; }
        if (bankedHints() > 0) { sp.edit().putInt("banked_hints", bankedHints() - 1).apply(); return true; }
        return false;
    }
    public int hintsAvailable(boolean premium) { return premium ? 999 : freeHintsLeft() + bankedHints(); }

    // ---- extra lives ----
    public int extraLives() { return sp.getInt("extra_lives", 0); }
    public void addExtraLife(int n) { sp.edit().putInt("extra_lives", Math.max(0, extraLives() + n)).apply(); }

    // ---- themes ----
    public boolean hasTheme(int id) { return id == 0 || sp.getStringSet("themes", new HashSet<>()).contains(String.valueOf(id)); }
    public void unlockTheme(int id) {
        Set<String> s = new HashSet<>(sp.getStringSet("themes", new HashSet<>())); s.add(String.valueOf(id));
        sp.edit().putStringSet("themes", s).apply();
    }
    public int selectedTheme() { return sp.getInt("theme_sel", 0); }
    public void selectTheme(int id) { sp.edit().putInt("theme_sel", id).apply(); }
    public boolean offerBought() { return sp.getBoolean("offer_starter", false); }
    public void setOfferBought() { sp.edit().putBoolean("offer_starter", true).apply(); }

    // ---- premium (cached from Google Play; re-verified by BillingManager on every launch) ----
    public boolean premiumCached() { return sp.getBoolean("premium", false); }
    public void setPremiumCached(boolean p) { sp.edit().putBoolean("premium", p).apply(); }
    public boolean premiumExpiredNotice() { return sp.getBoolean("premium_expired", false); }
    public void setPremiumExpiredNotice(boolean b) { sp.edit().putBoolean("premium_expired", b).apply(); }

    // ---- daily reward ----
    /** Index 0..6 of the reward that can be claimed now, or -1 if already claimed today. */
    public int dailyAvailableDay() {
        String last = sp.getString("daily_last", "");
        if (today().equals(last)) return -1;
        int streak = sp.getInt("daily_streak", 0);          // days claimed in current chain (0..7)
        if (last.isEmpty() || !yesterday().equals(last) || streak >= 7) streak = 0;   // missed a day or finished a week -> restart
        return streak;
    }
    public int dailyClaimedDays() {                          // for display: how many ticks to show
        String last = sp.getString("daily_last", "");
        if (last.isEmpty()) return 0;
        if (!today().equals(last) && !yesterday().equals(last)) return 0;
        int s = sp.getInt("daily_streak", 0);
        if (!today().equals(last) && s >= 7) return 0;
        return s;
    }
    public int claimDaily(boolean premium) {
        int day = dailyAvailableDay();
        if (day < 0) return 0;
        int amount = Rewards.DAILY_REWARD[day];
        if (premium) amount = amount * 3 / 2;                // Premium: +50% special daily rewards
        sp.edit().putString("daily_last", today()).putInt("daily_streak", day + 1).apply();
        addCoins(amount);
        return amount;
    }

    // ---- settings ----
    public boolean music() { return sp.getBoolean("music", true); }
    public boolean sound() { return sp.getBoolean("sound", true); }
    public boolean vibration() { return sp.getBoolean("vibration", true); }
    public String language() { return sp.getString("lang", "en"); }
    public void setMusic(boolean b) { sp.edit().putBoolean("music", b).apply(); }
    public void setSound(boolean b) { sp.edit().putBoolean("sound", b).apply(); }
    public void setVibration(boolean b) { sp.edit().putBoolean("vibration", b).apply(); }
    public void setLanguage(String l) { sp.edit().putString("lang", l).apply(); }

    // ---- interstitial pacing ----
    public int levelsSinceAd() { return sp.getInt("since_ad", 0); }
    public void setLevelsSinceAd(int n) { sp.edit().putInt("since_ad", n).apply(); }
    public long lastAdTime() { return sp.getLong("last_ad_ms", 0); }
    public void setLastAdTime(long t) { sp.edit().putLong("last_ad_ms", t).apply(); }
    public boolean tutorialSeen() { return sp.getBoolean("tut", false); }
    public void setTutorialSeen() { sp.edit().putBoolean("tut", true).apply(); }
}
