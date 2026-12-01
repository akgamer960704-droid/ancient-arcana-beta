package com.ancientarcana.forgemaster;

import com.ancientarcana.registry.ModMenuTypes;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.spells.SpellData;
import io.redspace.ironsspellbooks.item.Scroll;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public class ForgemasterMenu extends AbstractContainerMenu {
    private final SimpleContainer inputContainer = new SimpleContainer(2);
    private final CastSource castSource;

    public ForgemasterMenu(int containerId, Inventory playerInv, FriendlyByteBuf extraData) {
        this(containerId, playerInv, extraData != null ? extraData.readEnum(CastSource.class) : CastSource.SPELLBOOK);
    }

    public ForgemasterMenu(int containerId, Inventory playerInv, CastSource castSource) {
        super(ModMenuTypes.FORGEMASTER_MENU.get(), containerId);
        this.castSource = castSource;

        // Two max-level Legendary scroll input slots
        this.addSlot(new LegendaryScrollSlot(this.inputContainer, 0, 38, 48));
        this.addSlot(new LegendaryScrollSlot(this.inputContainer, 1, 122, 48));

        // Player inventory (3 rows x 9 cols)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInv, col + row * 9 + 9, 8 + col * 18, 108 + row * 18));
            }
        }
        // Player hotbar
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInv, col, 8 + col * 18, 166));
        }
    }

    public CastSource getCastSource() {
        return this.castSource;
    }

    public ItemStack getFirstScroll() {
        return this.inputContainer.getItem(0);
    }

    public ItemStack getSecondScroll() {
        return this.inputContainer.getItem(1);
    }

    public void consumeInputs() {
        this.inputContainer.getItem(0).shrink(1);
        this.inputContainer.getItem(1).shrink(1);
        this.inputContainer.setChanged();
    }

    public static boolean isValidLegendaryMaxScroll(ItemStack stack) {
        if (stack.isEmpty() || !(stack.getItem() instanceof Scroll)) {
            return false;
        }
        SpellData data = ISpellContainer.get(stack).getSpellAtIndex(0);
        if (data == null || data == SpellData.EMPTY) {
            return false;
        }
        return FusedSpellManager.isEligibleForFusion(data.getSpell(), data.getLevel());
    }

    @Nullable
    public AbstractSpell getFirstSpell() {
        ItemStack stack = getFirstScroll();
        if (!isValidLegendaryMaxScroll(stack)) return null;
        return ISpellContainer.get(stack).getSpellAtIndex(0).getSpell();
    }

    @Nullable
    public AbstractSpell getSecondSpell() {
        ItemStack stack = getSecondScroll();
        if (!isValidLegendaryMaxScroll(stack)) return null;
        return ISpellContainer.get(stack).getSpellAtIndex(0).getSpell();
    }

    public boolean canStartForge() {
        AbstractSpell a = getFirstSpell();
        AbstractSpell b = getSecondSpell();
        return a != null && b != null && !a.equals(b);
    }

    @Override
    public boolean stillValid(Player player) {
        return player.isAlive();
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        this.clearContainer(player, this.inputContainer);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        ItemStack empty = ItemStack.EMPTY;
        Slot slot = this.slots.get(index);
        if (slot == null || !slot.hasItem()) {
            return empty;
        }
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();

        if (index < 2) {
            if (!this.moveItemStackTo(stack, 2, this.slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else {
            if (!isValidLegendaryMaxScroll(stack)) {
                return ItemStack.EMPTY;
            }
            if (!this.moveItemStackTo(stack, 0, 2, false)) {
                return ItemStack.EMPTY;
            }
        }

        if (stack.isEmpty()) {
            slot.set(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }

    private static class LegendaryScrollSlot extends Slot {
        public LegendaryScrollSlot(Container container, int slot, int x, int y) {
            super(container, slot, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return isValidLegendaryMaxScroll(stack);
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }
    }
}
