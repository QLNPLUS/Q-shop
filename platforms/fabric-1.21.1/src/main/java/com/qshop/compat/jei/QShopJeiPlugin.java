package com.qshop.compat.jei;

import com.qshop.QShopMod;
import com.qshop.client.JeiCatalogClientTransport;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.registration.IAdvancedRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;

/** JEI discovers this on the physical client; QShop itself never loads it. */
public final class QShopJeiPlugin implements IModPlugin {
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(QShopMod.MODID, "shop_catalog");

    @Override
    public ResourceLocation getPluginUid() {
        return ID;
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        if (JeiCatalogClientTransport.supported()) {
            registration.addRecipeCategories(new JeiTradeCategory(registration.getJeiHelpers().getGuiHelper()));
        }
    }

    @Override
    public void registerAdvanced(IAdvancedRegistration registration) {
        if (JeiCatalogClientTransport.supported()) {
            registration.addTypedRecipeManagerPlugin(JeiTradeCategory.TYPE, JeiCatalogClient.INSTANCE);
        }
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime runtime) {
        if (JeiCatalogClientTransport.supported()) JeiCatalogClient.INSTANCE.attach(runtime);
    }

    @Override
    public void onRuntimeUnavailable() {
        if (JeiCatalogClientTransport.supported()) JeiCatalogClient.INSTANCE.detach();
    }
}
