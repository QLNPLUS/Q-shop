package qa;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
public final class ProbeEntrypoint implements ClientModInitializer {
    public void onInitializeClient() { ClientTickEvents.END_CLIENT_TICK.register(QShopPricingObserver::tick); }
}
