package com.ancientarcana.util;

import com.ancientarcana.registry.ModSchools;
import com.ancientarcana.registry.ModSpells;
import com.ancientarcana.spell.IAncientSpell;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.capabilities.magic.SyncedSpellData;
import io.redspace.ironsspellbooks.player.ClientMagicData;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public class AncientSpellHelper {

    public static boolean isAncientSpell(AbstractSpell spell) {
        if (spell == null || spell == SpellRegistry.none()) {
            return false;
        }
        if (spell instanceof IAncientSpell) {
            return true;
        }
        return ModSchools.ANCIENT.isPresent() && ModSchools.ANCIENT.get().equals(spell.getSchoolType());
    }

    public static boolean isUnstoppableSpell(AbstractSpell spell) {
        return spell instanceof IAncientSpell ancient && ancient.isUnstoppableMythic();
    }

    public static boolean isForgemasterSpell(AbstractSpell spell) {
        return spell instanceof IAncientSpell ancient && ancient.isForgemasterUltimate();
    }

    public static boolean isFusedSpell(AbstractSpell spell) {
        return spell instanceof IAncientSpell ancient && ancient.isFusedSpell();
    }

    public static boolean usesCinematicCamera(AbstractSpell spell) {
        return spell instanceof IAncientSpell ancient && ancient.usesCinematicCamera();
    }

    /** Formats numbers using K notation from 1,000 onward (e.g. 1000 -> "1K", 50000 -> "50K", 100000 -> "100K"). */
    public static String formatCompactNumber(long value) {
        if (value >= 1_000_000L) {
            double m = value / 1_000_000.0D;
            return (Math.abs(m - Math.rint(m)) < 0.001D)
                    ? String.format(Locale.US, "%dM", Math.round(m))
                    : String.format(Locale.US, "%.1fM", m);
        }
        if (value >= 1_000L) {
            double k = value / 1_000.0D;
            return (Math.abs(k - Math.rint(k)) < 0.001D)
                    ? String.format(Locale.US, "%dK", Math.round(k))
                    : String.format(Locale.US, "%.1fK", k);
        }
        return Long.toString(value);
    }

    /** Formats real-world cooldown milliseconds cleanly (e.g. 2.5h, 5h, 10m). */
    public static String formatCooldownDuration(long ms) {
        if (ms <= 0L) {
            return "0s";
        }
        long totalSec = ms / 1000L;
        if (totalSec >= 3600L) {
            double hrs = totalSec / 3600.0D;
            if (Math.abs(hrs - Math.rint(hrs)) < 0.01D) {
                return String.format(Locale.US, "%dh", Math.round(hrs));
            }
            return String.format(Locale.US, "%.1fh", hrs);
        }
        if (totalSec >= 60L) {
            double mins = totalSec / 60.0D;
            if (Math.abs(mins - Math.rint(mins)) < 0.01D) {
                return String.format(Locale.US, "%dm", Math.round(mins));
            }
            return String.format(Locale.US, "%.1fm", mins);
        }
        return totalSec + "s";
    }

    private static int getGrimoireSortOrder(AbstractSpell spell) {
        if (ModSpells.DISINTEGRATION.isPresent() && spell == ModSpells.DISINTEGRATION.get()) {
            return 0;
        }
        if (ModSpells.DIVINE_JUDGEMENT.isPresent() && spell == ModSpells.DIVINE_JUDGEMENT.get()) {
            return 1;
        }
        if (isForgemasterSpell(spell)) {
            return 999;
        }
        return 100;
    }

    public static List<AbstractSpell> getGrimoireSpells() {
        List<AbstractSpell> spells = new ArrayList<>();
        if (!ModSchools.ANCIENT.isPresent()) {
            return spells;
        }
        for (AbstractSpell spell : SpellRegistry.getEnabledSpells()) {
            if (isAncientSpell(spell) && !isFusedSpell(spell)) {
                spells.add(spell);
            }
        }
        spells.sort(Comparator
                .comparingInt(AncientSpellHelper::getGrimoireSortOrder)
                .thenComparing(AbstractSpell::getSpellId));
        return spells;
    }

    public static boolean isSpellLearned(Player player, AbstractSpell spell) {
        if (player == null || spell == null) {
            return false;
        }
        if (player.level().isClientSide) {
            SyncedSpellData synced = ClientMagicData.getSyncedSpellData(player);
            return synced != null && synced.isSpellLearned(spell);
        }
        MagicData magicData = MagicData.getPlayerMagicData(player);
        return magicData != null && magicData.getSyncedData().isSpellLearned(spell);
    }

    public static boolean hasLearnedAllPrerequisiteAncientSpells(Player player) {
        List<AbstractSpell> spells = getGrimoireSpells();
        boolean foundAnyPrereq = false;
        for (AbstractSpell spell : spells) {
            if (isForgemasterSpell(spell)) {
                continue;
            }
            foundAnyPrereq = true;
            if (!isSpellLearned(player, spell)) {
                return false;
            }
        }
        return foundAnyPrereq;
    }
}
