package com.qshop.cmd;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.qshop.api.RequesterVisibility.Mode;
import com.qshop.shop.Shop;
import com.qshop.shop.ShopManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

import java.util.Locale;
import java.util.function.Predicate;

/** Operator-only authoring for Requester policy, independent of the versioned editor transport. */
public final class RequesterVisibilityCommands {
    private static final String SHOP = "shop";
    private static final String TAB = "tab";
    private static final String ENTRY = "entry";

    private RequesterVisibilityCommands() {}

    public static LiteralArgumentBuilder<CommandSourceStack> node(Predicate<CommandSourceStack> admin) {
        return Commands.literal("requester").requires(admin)
                .then(Commands.literal("visibility")
                        .then(Commands.argument(SHOP, StringArgumentType.word())
                                .then(Commands.literal(SHOP).then(mode(0)))
                                .then(Commands.literal(TAB)
                                        .then(Commands.argument(TAB, IntegerArgumentType.integer(0)).then(mode(1))))
                                .then(Commands.literal(ENTRY)
                                        .then(Commands.argument(TAB, IntegerArgumentType.integer(0))
                                                .then(Commands.argument(ENTRY, IntegerArgumentType.integer(0)).then(mode(2)))))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> mode(int depth) {
        return Commands.argument("mode", StringArgumentType.word())
                .suggests((context, suggestions) -> {
                    String prefix = suggestions.getRemainingLowerCase();
                    for (Mode mode : Mode.values()) {
                        String word = mode.name().toLowerCase(Locale.ROOT);
                        if (word.startsWith(prefix)) suggestions.suggest(word);
                    }
                    return suggestions.buildFuture();
                })
                .executes(context -> change(context, depth));
    }

    private static int change(CommandContext<CommandSourceStack> ctx, int depth) {
        Shop shop = ShopManager.get(StringArgumentType.getString(ctx, SHOP));
        int tab = depth >= 1 ? IntegerArgumentType.getInteger(ctx, TAB) : -1;
        int entry = depth >= 2 ? IntegerArgumentType.getInteger(ctx, ENTRY) : -1;
        if (shop == null || tab >= shop.tabs.size() || (entry >= 0 && entry >= shop.tabs.get(tab).entries.size())) {
            ctx.getSource().sendFailure(Component.translatable("qshop.requester.cmd.target_missing"));
            return 0;
        }
        Mode mode;
        try {
            mode = Mode.valueOf(StringArgumentType.getString(ctx, "mode").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException invalid) {
            ctx.getSource().sendFailure(Component.translatable("qshop.requester.cmd.invalid_mode"));
            return 0;
        }
        Mode previous;
        if (entry >= 0) {
            var target = shop.tabs.get(tab).entries.get(entry);
            previous = target.requesterVisibility;
            target.requesterVisibility = mode;
        } else if (tab >= 0) {
            var target = shop.tabs.get(tab);
            previous = target.requesterVisibility;
            target.requesterVisibility = mode;
        } else {
            previous = shop.requesterVisibility;
            shop.requesterVisibility = mode;
        }
        if (!ShopManager.saveRequesterVisibility(shop, tab, entry)) {
            if (entry >= 0) shop.tabs.get(tab).entries.get(entry).requesterVisibility = previous;
            else if (tab >= 0) shop.tabs.get(tab).requesterVisibility = previous;
            else shop.requesterVisibility = previous;
            ctx.getSource().sendFailure(Component.translatable("qshop.requester.cmd.save_failed"));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatable("qshop.requester.cmd.updated", shop.id,
                Component.translatable("qshop.requester.mode." + mode.name().toLowerCase(Locale.ROOT))), true);
        return 1;
    }
}
