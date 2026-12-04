package com.ancientarcana.command;

import com.ancientarcana.entity.EldritchManuscriptEntity;
import com.ancientarcana.event.OverdrawEvents;
import com.ancientarcana.util.AncientSpellHelper;
import com.ancientarcana.util.RealClockCooldownManager;
import com.mojang.brigadier.CommandDispatcher;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.capabilities.magic.SyncedSpellData;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.List;

/**
 * Creative-ONLY testing command to reset learned spells in the Ancient Grimoire and Eldritch Manuscript:
 *   /ancient reset grimoire    - Resets all learned Ancient Grimoire spells
 *   /ancient reset manuscript  - Resets all learned Eldritch Manuscript spells
 *   /ancient reset cooldowns   - Clears all Ancient real-clock cooldowns & Passive Effects
 *   /ancient reset all         - Resets Grimoire, Manuscript, cooldowns, and Passive Effects
 * Strictly disabled in Survival / Adventure / Spectator mode.
 */
public class AncientResetCommand {

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("ancient")
                .requires(source -> source.hasPermission(0))
                .then(Commands.literal("reset")
                        .then(Commands.literal("grimoire")
                                .executes(ctx -> executeReset(ctx.getSource(), ResetTarget.GRIMOIRE)))
                        .then(Commands.literal("manuscript")
                                .executes(ctx -> executeReset(ctx.getSource(), ResetTarget.MANUSCRIPT)))
                        .then(Commands.literal("cooldowns")
                                .executes(ctx -> executeReset(ctx.getSource(), ResetTarget.COOLDOWNS)))
                        .then(Commands.literal("all")
                                .executes(ctx -> executeReset(ctx.getSource(), ResetTarget.ALL)))));
    }

    private enum ResetTarget {
        GRIMOIRE, MANUSCRIPT, COOLDOWNS, ALL
    }

    private static int executeReset(CommandSourceStack source, ResetTarget target) {
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            source.sendFailure(Component.literal("Only players can run /ancient reset."));
            return 0;
        }
        // Strictly enforce Creative mode ONLY — blocked in Survival even with cheats enabled
        if (!player.getAbilities().instabuild) {
            source.sendFailure(Component.translatable("message.ancient_arcana.reset_creative_only")
                    .withStyle(ChatFormatting.RED));
            return 0;
        }

        int grimoireCleared = 0;
        int manuscriptCleared = 0;

        if (target == ResetTarget.GRIMOIRE || target == ResetTarget.ALL) {
            grimoireCleared = forgetSpells(player, AncientSpellHelper.getGrimoireSpells());
        }
        if (target == ResetTarget.MANUSCRIPT || target == ResetTarget.ALL) {
            manuscriptCleared = forgetSpells(player, EldritchManuscriptEntity.getAllEldritchSpells());
        }
        if (target == ResetTarget.COOLDOWNS || target == ResetTarget.ALL) {
            RealClockCooldownManager.clearAllAncientCooldowns(player);
            OverdrawEvents.forceClearPassiveEffects(player);
        }

        switch (target) {
            case GRIMOIRE -> player.sendSystemMessage(
                    Component.translatable("message.ancient_arcana.reset_grimoire_done", grimoireCleared)
                            .withStyle(ChatFormatting.GOLD));
            case MANUSCRIPT -> player.sendSystemMessage(
                    Component.translatable("message.ancient_arcana.reset_manuscript_done", manuscriptCleared)
                            .withStyle(ChatFormatting.AQUA));
            case COOLDOWNS -> player.sendSystemMessage(
                    Component.translatable("message.ancient_arcana.reset_cooldowns_done")
                            .withStyle(ChatFormatting.GREEN));
            case ALL -> player.sendSystemMessage(
                    Component.translatable("message.ancient_arcana.reset_all_done", grimoireCleared, manuscriptCleared)
                            .withStyle(ChatFormatting.GOLD));
        }
        return 1;
    }

    @SuppressWarnings("unchecked")
    private static int forgetSpells(ServerPlayer player, List<AbstractSpell> spells) {
        MagicData magicData = MagicData.getPlayerMagicData(player);
        if (magicData == null) {
            return 0;
        }
        SyncedSpellData synced = magicData.getSyncedData();
        int removed = 0;

        for (AbstractSpell spell : spells) {
            if (spell == null || !synced.isSpellLearned(spell)) {
                continue;
            }
            if (tryInvokeForgetMethod(synced, spell) || tryRemoveFromLearnedSet(synced, spell)) {
                removed++;
            }
        }

        if (removed > 0) {
            triggerSync(synced);
        }
        return removed;
    }

    private static boolean tryInvokeForgetMethod(SyncedSpellData synced, AbstractSpell spell) {
        for (String name : new String[]{"forgetSpell", "unlearnSpell"}) {
            try {
                Method m = SyncedSpellData.class.getMethod(name, AbstractSpell.class);
                m.invoke(synced, spell);
                return true;
            } catch (Throwable ignored) {
            }
            try {
                Method m = SyncedSpellData.class.getMethod(name, AbstractSpell.class, boolean.class);
                m.invoke(synced, spell, true);
                return true;
            } catch (Throwable ignored) {
            }
            try {
                Method m = SyncedSpellData.class.getMethod(name, String.class);
                m.invoke(synced, spell.getSpellId());
                return true;
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    private static boolean tryRemoveFromLearnedSet(SyncedSpellData synced, AbstractSpell spell) {
        for (Field f : SyncedSpellData.class.getDeclaredFields()) {
            if (Collection.class.isAssignableFrom(f.getType())) {
                try {
                    f.setAccessible(true);
                    Object val = f.get(synced);
                    if (val instanceof Collection<?> col) {
                        if (col.remove(spell.getSpellId()) || col.remove(spell)) {
                            return true;
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return false;
    }

    private static void triggerSync(SyncedSpellData synced) {
        for (String name : new String[]{"doSync", "syncToPlayer"}) {
            try {
                Method m = SyncedSpellData.class.getDeclaredMethod(name);
                m.setAccessible(true);
                m.invoke(synced);
                return;
            } catch (Throwable ignored) {
            }
        }
    }
}
