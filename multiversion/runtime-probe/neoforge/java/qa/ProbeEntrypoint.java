package qa;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.fml.common.Mod;
@Mod("qshop_pricing_probe")
public final class ProbeEntrypoint {
    public ProbeEntrypoint() {
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> QShopPricingObserver.tick(Minecraft.getInstance()));
    }
}
