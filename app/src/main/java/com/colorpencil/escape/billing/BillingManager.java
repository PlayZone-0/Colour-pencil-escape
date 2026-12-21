package com.colorpencil.escape.billing;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.billingclient.api.AcknowledgePurchaseParams;
import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingFlowParams;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.PendingPurchasesParams;
import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.Purchase;
import com.android.billingclient.api.PurchasesUpdatedListener;
import com.android.billingclient.api.QueryProductDetailsParams;
import com.android.billingclient.api.QueryPurchasesParams;
import com.colorpencil.escape.BuildConfig;
import com.colorpencil.escape.data.SaveManager;

import java.util.List;

/**
 * Real Google Play Billing (subscription). Premium is granted ONLY when Google Play reports a PURCHASED
 * subscription for our product id; it is re-queried on every launch/restore, so cancelled or expired
 * subscriptions are revoked. Nothing is ever granted locally without Play's confirmation.
 * For tamper-proof verification in production, also verify purchase tokens on your server with the
 * Google Play Developer API (purchases.subscriptionsv2.get) - see README.
 */
public final class BillingManager implements PurchasesUpdatedListener {
    public interface Listener { void onPremiumChanged(boolean premium); void onMessage(String msg); void onPriceLoaded(String price); }

    private final Context ctx; private final SaveManager save; private final Handler main = new Handler(Looper.getMainLooper());
    private BillingClient client; private ProductDetails details; private Listener listener; private boolean ready;
    private String price;

    public BillingManager(Context c, SaveManager s) { ctx = c.getApplicationContext(); save = s; }
    public void setListener(Listener l) { listener = l; }
    public boolean isPremium() { return save.premiumCached(); }
    @Nullable public String price() { return price; }

    public void connect() {
        client = BillingClient.newBuilder(ctx).setListener(this)
                .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build()).build();
        client.startConnection(new BillingClientStateListener() {
            @Override public void onBillingSetupFinished(@NonNull BillingResult r) {
                ready = r.getResponseCode() == BillingClient.BillingResponseCode.OK;
                if (ready) { queryDetails(); refresh(false); }
            }
            @Override public void onBillingServiceDisconnected() { ready = false; }
        });
    }

    private void queryDetails() {
        QueryProductDetailsParams.Product p = QueryProductDetailsParams.Product.newBuilder()
                .setProductId(BuildConfig.PREMIUM_PRODUCT_ID).setProductType(BillingClient.ProductType.SUBS).build();
        client.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(List.of(p)).build(),
            (result, list) -> {
                if (result.getResponseCode() == BillingClient.BillingResponseCode.OK && list != null && !list.isEmpty()) {
                    details = list.get(0);
                    List<ProductDetails.SubscriptionOfferDetails> offers = details.getSubscriptionOfferDetails();
                    if (offers != null && !offers.isEmpty()) {
                        List<ProductDetails.PricingPhase> ph = offers.get(0).getPricingPhases().getPricingPhaseList();
                        price = ph.get(ph.size() - 1).getFormattedPrice();
                        main.post(() -> { if (listener != null) listener.onPriceLoaded(price); });
                    }
                }
            });
    }

    /** Re-checks Google Play for active subscriptions (used on launch and by "Restore purchases"). */
    public void refresh(final boolean userInitiated) {
        if (client == null || !ready) {
            if (userInitiated) msg("Google Play Billing isn't available right now. Check your connection and try again.");
            if (client != null && !client.isReady()) connect();
            return;
        }
        client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build(), (r, list) -> {
            if (r.getResponseCode() != BillingClient.BillingResponseCode.OK) { if (userInitiated) msg("Couldn't reach Google Play: " + r.getDebugMessage()); return; }
            boolean active = false;
            for (Purchase p : list) if (isOurs(p) && p.getPurchaseState() == Purchase.PurchaseState.PURCHASED) { active = true; ack(p); }
            final boolean a = active;
            main.post(() -> {
                setPremium(a);
                if (userInitiated) msg(a ? "Premium restored. Thank you!" : "No active subscription found for this Google account.");
            });
        });
    }

    private boolean isOurs(Purchase p) { return p.getProducts().contains(BuildConfig.PREMIUM_PRODUCT_ID); }

    public void subscribe(Activity a) {
        if (client == null || !ready || details == null || details.getSubscriptionOfferDetails() == null || details.getSubscriptionOfferDetails().isEmpty()) {
            msg("Subscriptions are unavailable right now. Make sure you're online, signed in to Google Play, and that this app was installed from Google Play (the subscription product must be active in Play Console).");
            if (client != null && ready) queryDetails();
            return;
        }
        BillingFlowParams.ProductDetailsParams pd = BillingFlowParams.ProductDetailsParams.newBuilder()
                .setProductDetails(details).setOfferToken(details.getSubscriptionOfferDetails().get(0).getOfferToken()).build();
        BillingResult r = client.launchBillingFlow(a, BillingFlowParams.newBuilder().setProductDetailsParamsList(List.of(pd)).build());
        if (r.getResponseCode() != BillingClient.BillingResponseCode.OK) msg("Couldn't start purchase: " + r.getDebugMessage());
    }

    @Override public void onPurchasesUpdated(@NonNull BillingResult r, @Nullable List<Purchase> purchases) {
        int code = r.getResponseCode();
        if (code == BillingClient.BillingResponseCode.OK && purchases != null) {
            for (Purchase p : purchases) {
                if (!isOurs(p)) continue;
                if (p.getPurchaseState() == Purchase.PurchaseState.PURCHASED) { ack(p); main.post(() -> { setPremium(true); msg("Premium activated. Enjoy!"); }); }
                else if (p.getPurchaseState() == Purchase.PurchaseState.PENDING) msg("Your payment is pending. Premium unlocks once Google Play confirms it.");
            }
        } else if (code == BillingClient.BillingResponseCode.USER_CANCELED) msg("Purchase cancelled.");
        else if (code == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) refresh(true);
        else msg("Purchase failed (" + code + "): " + r.getDebugMessage());
    }

    private void ack(Purchase p) {
        if (p.isAcknowledged()) return;
        client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.getPurchaseToken()).build(), r -> {});
    }

    private void setPremium(boolean prem) {
        boolean was = save.premiumCached();
        if (was && !prem) save.setPremiumExpiredNotice(true);
        if (prem) save.setPremiumExpiredNotice(false);
        save.setPremiumCached(prem);
        if (listener != null) listener.onPremiumChanged(prem);
    }
    private void msg(final String m) { main.post(() -> { if (listener != null) listener.onMessage(m); }); }
    public void destroy() { if (client != null) client.endConnection(); }
}
