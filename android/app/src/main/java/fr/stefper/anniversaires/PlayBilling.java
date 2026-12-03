package fr.stefper.anniversaires;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;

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

import java.util.Collections;
import java.util.List;

/**
 * Achat intégré Google Play « premium » (produit ponctuel, non consommable).
 * Le résultat est renvoyé à la page par un rappel JavaScript.
 */
public class PlayBilling implements PurchasesUpdatedListener {

    /** Identifiant du produit à créer dans la Play Console (Monétiser > Produits ponctuels). */
    public static final String PRODUCT_ID = "premium";

    private static final String PREFS = "play_billing";
    private static final String KEY_OWNED = "premium_owned";

    /** Reçoit les évènements à transmettre à la page. */
    public interface Listener {
        void onPrice(String formattedPrice);
        /** state : owned, purchased, pending, error */
        void onPurchaseState(String state, String message);
    }

    private final Activity activity;
    private final Listener listener;
    private final BillingClient client;
    private ProductDetails product;
    private boolean ready;

    public PlayBilling(Activity activity, Listener listener) {
        this.activity = activity;
        this.listener = listener;
        this.client = BillingClient.newBuilder(activity)
                .setListener(this)
                .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
                .enableAutoServiceReconnection()
                .build();
        connect();
    }

    private void connect() {
        client.startConnection(new BillingClientStateListener() {
            @Override
            public void onBillingSetupFinished(BillingResult result) {
                if (result.getResponseCode() != BillingClient.BillingResponseCode.OK) return;
                ready = true;
                loadProduct();
                restorePurchases();
            }

            @Override
            public void onBillingServiceDisconnected() {
                ready = false;
            }
        });
    }

    /** Premium déjà acheté sur ce compte (mémorisé localement, revérifié à chaque lancement). */
    public boolean isOwned() {
        return prefs().getBoolean(KEY_OWNED, false);
    }

    private SharedPreferences prefs() {
        return activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private void setOwned(boolean owned) {
        prefs().edit().putBoolean(KEY_OWNED, owned).apply();
    }

    private void loadProduct() {
        QueryProductDetailsParams params = QueryProductDetailsParams.newBuilder()
                .setProductList(Collections.singletonList(
                        QueryProductDetailsParams.Product.newBuilder()
                                .setProductId(PRODUCT_ID)
                                .setProductType(BillingClient.ProductType.INAPP)
                                .build()))
                .build();
        client.queryProductDetailsAsync(params, (result, details) -> {
            if (result.getResponseCode() != BillingClient.BillingResponseCode.OK || details == null) return;
            List<ProductDetails> list = details.getProductDetailsList();
            if (list == null || list.isEmpty()) return;
            product = list.get(0);
            ProductDetails.OneTimePurchaseOfferDetails offer = product.getOneTimePurchaseOfferDetails();
            if (offer != null) listener.onPrice(offer.getFormattedPrice());
        });
    }

    /** Vérifie les achats existants (réinstallation, nouveau téléphone). */
    public void restorePurchases() {
        if (!ready) return;
        client.queryPurchasesAsync(
                QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build(),
                (result, purchases) -> {
                    if (result.getResponseCode() != BillingClient.BillingResponseCode.OK) return;
                    boolean owned = false;
                    for (Purchase p : purchases) {
                        if (!p.getProducts().contains(PRODUCT_ID)) continue;
                        if (p.getPurchaseState() == Purchase.PurchaseState.PURCHASED) {
                            owned = true;
                            acknowledge(p);
                        }
                    }
                    boolean before = isOwned();
                    setOwned(owned);
                    if (owned) listener.onPurchaseState("owned", null);
                    else if (before) listener.onPurchaseState("revoked", null);
                });
    }

    /** Ouvre la fenêtre de paiement Google Play. */
    public void buy() {
        if (!ready || product == null) {
            listener.onPurchaseState("error", "Google Play n'est pas encore prêt. Vérifie ta connexion et réessaie.");
            if (!ready) connect(); else loadProduct();
            return;
        }
        BillingFlowParams params = BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(Collections.singletonList(
                        BillingFlowParams.ProductDetailsParams.newBuilder()
                                .setProductDetails(product)
                                .build()))
                .build();
        BillingResult r = client.launchBillingFlow(activity, params);
        if (r.getResponseCode() == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) {
            restorePurchases();
        } else if (r.getResponseCode() != BillingClient.BillingResponseCode.OK) {
            listener.onPurchaseState("error", null);
        }
    }

    @Override
    public void onPurchasesUpdated(BillingResult result, List<Purchase> purchases) {
        int code = result.getResponseCode();
        if (code == BillingClient.BillingResponseCode.OK && purchases != null) {
            for (Purchase p : purchases) {
                if (!p.getProducts().contains(PRODUCT_ID)) continue;
                if (p.getPurchaseState() == Purchase.PurchaseState.PURCHASED) {
                    setOwned(true);
                    acknowledge(p);
                    listener.onPurchaseState("purchased", null);
                } else if (p.getPurchaseState() == Purchase.PurchaseState.PENDING) {
                    listener.onPurchaseState("pending", null);
                }
            }
        } else if (code == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) {
            restorePurchases();
        } else if (code != BillingClient.BillingResponseCode.USER_CANCELED) {
            listener.onPurchaseState("error", null);
        }
    }

    /** Sans accusé de réception sous 3 jours, Google rembourse l'achat. */
    private void acknowledge(Purchase p) {
        if (p.isAcknowledged()) return;
        client.acknowledgePurchase(
                AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.getPurchaseToken()).build(),
                r -> { });
    }

    public void destroy() {
        client.endConnection();
    }
}
