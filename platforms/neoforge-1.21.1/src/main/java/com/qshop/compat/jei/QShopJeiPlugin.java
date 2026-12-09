package com.qshop.compat.jei;

import com.qshop.QShopMod;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.registration.IAdvancedRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;

/** JEI discovers this on the physical client; QShop itself never loads it. */
@JeiPlugin
public final class QShopJeiPlugin implements IModPlugin {
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(QShopMod.MODID, "shop_catalog");
    private static final DefaultArtifactVersion MINIMUM = new DefaultArtifactVersion("19.27.0.335");

    @Override
    public ResourceLocation getPluginUid() {
        return ID;
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        if (supported()) {
            registration.addRecipeCategories(new JeiTradeCategory(registration.getJeiHelpers().getGuiHelper()));
        }
    }

    @Override
    public void registerAdvanced(IAdvancedRegistration registration) {
        if (supported()) {
            registration.addTypedRecipeManagerPlugin(JeiTradeCategory.TYPE, JeiCatalogClient.INSTANCE);
        }
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime runtime) {
        if (supported()) JeiCatalogClient.INSTANCE.attach(runtime);
    }

    @Override
    public void onRuntimeUnavailable() {
        if (supported()) JeiCatalogClient.INSTANCE.detach();
    }

    private static boolean supported() {
        return ModList.get().getModContainerById("jei")
                .map(mod -> mod.getModInfo().getVersion().compareTo(MINIMUM) >= 0)
                .orElse(false);
    }
}
