package com.colorpencil.escape.ads;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import com.colorpencil.escape.BuildConfig;
import com.colorpencil.escape.data.SaveManager;
import com.google.android.gms.ads.AdError;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.FullScreenContentCallback;
import com.google.android.gms.ads.LoadAdError;
import com.google.android.gms.ads.MobileAds;
import com.google.android.gms.ads.interstitial.InterstitialAd;
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback;
import com.google.android.gms.ads.rewarded.RewardedAd;
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback;
import com.google.android.ump.ConsentInformation;
import com.google.android.ump.ConsentRequestParameters;
import com.google.android.ump.UserMessagingPlatform;

import java.util.function.BooleanSupplier;

/**
 * AdMob wrapper. Rules enforced here:
 *  - a reward is reported ONLY when the user-earned-reward callback fired;
 *  - interstitials are shown only from non-gameplay screens, max 1 per 3 completed levels and 3 minutes apart;
 *  - nothing loads or shows for Premium users;
 *  - IDs come from BuildConfig (default = Google's official test IDs).
 */
public final class AdManager {
    public interface RewardCallback { void onResult(boolean rewarded, String error); }

    private static final long MIN_INTERSTITIAL_GAP_MS = 3 * 60 * 1000L;
    private static final int MIN_LEVELS_BETWEEN = 3;

    private final Activity act; private final SaveManager save; private final BooleanSupplier isPremium;
    private final Handler main = new Handler(Looper.getMainLooper());
    private RewardedAd rewarded; private InterstitialAd interstitial;
    private boolean started, loadingR, loadingI;

    public AdManager(Activity a, SaveManager s, BooleanSupplier premium) { act = a; save = s; isPremium = premium; }

    /** Collects consent (UMP / GDPR) first, then starts the Mobile Ads SDK. */
    public void init() {
        final ConsentInformation ci = UserMessagingPlatform.getConsentInformation(act);
        ci.requestConsentInfoUpdate(act, new ConsentRequestParameters.Builder().build(),
            () -> UserMessagingPlatform.loadAndShowConsentFormIfRequired(act, err -> { if (ci.canRequestAds()) start(); }),
            err -> { if (ci.canRequestAds()) start(); });
        if (ci.canRequestAds()) start();
    }

    private void start() {
        if (started) return;
        started = true;
        MobileAds.initialize(act, s -> { loadRewarded(); loadInterstitial(); });
    }

    public void loadRewarded() {
        if (!started || loadingR || rewarded != null) return;
        loadingR = true;
        RewardedAd.load(act, BuildConfig.ADMOB_REWARDED_ID, new AdRequest.Builder().build(), new RewardedAdLoadCallback() {
            @Override public void onAdLoaded(@NonNull RewardedAd ad) { rewarded = ad; loadingR = false; }
            @Override public void onAdFailedToLoad(@NonNull LoadAdError e) { rewarded = null; loadingR = false; main.postDelayed(AdManager.this::loadRewarded, 30_000); }
        });
    }

    public void loadInterstitial() {
        if (!started || loadingI || interstitial != null || isPremium.getAsBoolean()) return;
        loadingI = true;
        InterstitialAd.load(act, BuildConfig.ADMOB_INTERSTITIAL_ID, new AdRequest.Builder().build(), new InterstitialAdLoadCallback() {
            @Override public void onAdLoaded(@NonNull InterstitialAd ad) { interstitial = ad; loadingI = false; }
            @Override public void onAdFailedToLoad(@NonNull LoadAdError e) { interstitial = null; loadingI = false; main.postDelayed(AdManager.this::loadInterstitial, 60_000); }
        });
    }

    public boolean rewardedReady() { return rewarded != null; }

    /** Shows a rewarded ad. cb.onResult(true,null) only after the user actually earned the reward. */
    public void showRewarded(final RewardCallback cb) {
        if (rewarded == null) { loadRewarded(); cb.onResult(false, "The ad isn't ready yet. Please try again in a moment."); return; }
        final RewardedAd ad = rewarded; rewarded = null;
        final boolean[] earned = {false};
        ad.setFullScreenContentCallback(new FullScreenContentCallback() {
            @Override public void onAdDismissedFullScreenContent() { loadRewarded(); cb.onResult(earned[0], earned[0] ? null : "Watch the full ad to get the reward."); }
            @Override public void onAdFailedToShowFullScreenContent(@NonNull AdError e) { loadRewarded(); cb.onResult(false, "Couldn't show the ad. Please try again."); }
        });
        ad.show(act, item -> earned[0] = true);
    }

    /** Called only from the Level-Complete screen (never during a puzzle). Always runs `then` afterwards. */
    public void maybeShowInterstitial(final Runnable then) {
        int n = save.levelsSinceAd() + 1; save.setLevelsSinceAd(n);
        boolean due = !isPremium.getAsBoolean() && n >= MIN_LEVELS_BETWEEN
                && System.currentTimeMillis() - save.lastAdTime() > MIN_INTERSTITIAL_GAP_MS && interstitial != null;
        if (!due) { loadInterstitial(); then.run(); return; }
        final InterstitialAd ad = interstitial; interstitial = null;
        ad.setFullScreenContentCallback(new FullScreenContentCallback() {
            @Override public void onAdDismissedFullScreenContent() { save.setLevelsSinceAd(0); save.setLastAdTime(System.currentTimeMillis()); loadInterstitial(); then.run(); }
            @Override public void onAdFailedToShowFullScreenContent(@NonNull AdError e) { loadInterstitial(); then.run(); }
        });
        ad.show(act);
    }
}
