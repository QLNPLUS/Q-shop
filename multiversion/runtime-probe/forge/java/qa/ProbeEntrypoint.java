package qa;
import net.minecraft.client.Minecraft;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
@Mod("qshop_pricing_probe")
public final class ProbeEntrypoint {
    public ProbeEntrypoint() {
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent e) -> {
            if (e.phase == TickEvent.Phase.END) QShopPricingObserver.tick(Minecraft.getInstance());
        });
    }
}
