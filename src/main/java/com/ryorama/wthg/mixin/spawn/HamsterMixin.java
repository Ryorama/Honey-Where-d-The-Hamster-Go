package com.ryorama.wthg.mixin.spawn;

import com.github.alexmodguy.alexscaves.server.block.ACBlockRegistry;
import com.github.alexmodguy.alexscaves.server.block.blockentity.NuclearSirenBlockEntity;
import com.github.alexmodguy.alexscaves.server.block.poi.ACPOIRegistry;
import com.google.common.base.Predicates;
import com.moulberry.mixinconstraints.annotations.IfModLoaded;
import com.ninni.spawn.server.entity.Hamster;
import com.ninni.spawn.server.entity.common.JsonVariantHolder;
import com.ryorama.wthg.utils.Utils;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.ContainerListener;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HasCustomInventoryScreen;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.stream.Stream;

@IfModLoaded("spawn")
@Mixin(Hamster.class)
public abstract class HamsterMixin extends TamableAnimal implements InventoryCarrier, ContainerListener, HasCustomInventoryScreen, JsonVariantHolder {
    @Shadow(remap = false) public abstract SimpleContainer getInventory();

    @Final
    @Shadow(remap = false) private static EntityDataAccessor<Float> PUFF_TICKS;

    private static final EntityDataAccessor<Boolean> HAS_EATEN_NUKE;
    private static final EntityDataAccessor<Integer> NUKE_TIMER;

    protected HamsterMixin(EntityType<? extends TamableAnimal> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(at = @At("TAIL"), method = "tick")
    public void tick(CallbackInfo ci) {
        if (!this.level().isClientSide()) {
            if (hasEatenNuke()) {
                if ((this.tickCount + this.getId()) % 10 == 0) {
                    Level var2 = this.level();
                    if (var2 instanceof ServerLevel) {
                        ServerLevel serverLevel = (ServerLevel)var2;
                        this.getNearbySirens(serverLevel, 256).forEach(this::activateSiren);
                    }
                }
                this.entityData.set(PUFF_TICKS, 0.8F + (float) this.getNukeTimer() / 300.0F);
                int t = this.getNukeTimer() + 1;
                this.setNukeTimer(t);
                if (t >= 100 || this.isDeadOrDying()) {
                    Utils.createNukeExplosion(this.level(), this);
                    this.hurt(this.damageSources().explosion(this, null), Float.MAX_VALUE);
                    this.discard();
                }
            }
        }
    }

    @Inject(at = @At("TAIL"), method = "defineSynchedData")
    protected void defineSynchedData(CallbackInfo ci) {
        this.entityData.define(HAS_EATEN_NUKE, false);
        this.entityData.define(NUKE_TIMER, 0);
    }

    @Inject(at = @At("TAIL"), method = "addAdditionalSaveData")
    public void addAdditionalSaveData(CompoundTag tag, CallbackInfo ci) {
        tag.putBoolean("HasEatenNuke", this.hasEatenNuke());
        tag.putInt("NukeTimer", this.getNukeTimer());
    }

    @Inject(at = @At("TAIL"), method = "readAdditionalSaveData")
    public void readAdditionalSaveData(CompoundTag tag, CallbackInfo ci) {
        if (tag.contains("HasEatenNuke")) {
            this.setHasEatenNuke(tag.getBoolean("HasEatenNuke"));
        }

        if (tag.contains("NukeTimer")) {
            this.setNukeTimer(tag.getInt("NukeTimer"));
        }
    }

    @Inject(at = @At("TAIL"), method = "getSwelling", remap = false)
    public void getSwelling(float partialTick, CallbackInfoReturnable<Float> cir) {
        if (!this.hasEatenNuke()) {
            cir.setReturnValue(0.0F);
        } else {
            float t = ((float)this.getNukeTimer() + partialTick) / 100.0F;
            t = Mth.clamp(t, 0.0F, 1.0F);
            cir.setReturnValue(t);
        }
    }

    @Inject(at = @At("HEAD"), method = "mobInteract")
    public void mobInteract(Player player, InteractionHand interactionHand, CallbackInfoReturnable<InteractionResult> cir) {
        if (!this.level().isClientSide()) {
            if (player.getItemInHand(interactionHand).is(Items.FLINT_AND_STEEL) || player.getItemInHand(interactionHand).is(Items.FIRE_CHARGE)) {
                for (int i = 0; i < this.getInventory().getContainerSize(); i++) {
                    if (this.getInventory().getItem(i).getItem().equals(ACBlockRegistry.NUCLEAR_BOMB.get().asItem())) {
                        this.level().playSound(null, this.blockPosition(), SoundEvents.TNT_PRIMED, SoundSource.BLOCKS, 1.0F, 0.5F);
                        this.setHasEatenNuke(true);
                        this.setNukeTimer(0);
                        this.entityData.set(PUFF_TICKS, 0.8F);
                    }
                }
            }
        }
    }

    public boolean hasEatenNuke() {
        return this.entityData.get(HAS_EATEN_NUKE);
    }

    public void setHasEatenNuke(boolean value) {
        this.entityData.set(HAS_EATEN_NUKE, value);
    }

    public int getNukeTimer() {
        return this.entityData.get(NUKE_TIMER);
    }

    public void setNukeTimer(int ticks) {
        this.entityData.set(NUKE_TIMER, ticks);
    }

    static {
        HAS_EATEN_NUKE = SynchedEntityData.defineId(Hamster.class, EntityDataSerializers.BOOLEAN);
        NUKE_TIMER = SynchedEntityData.defineId(Hamster.class, EntityDataSerializers.INT);
    }

    private void activateSiren(BlockPos pos) {
        BlockEntity var3 = this.level().getBlockEntity(pos);
        if (var3 instanceof NuclearSirenBlockEntity nuclearSirenBlock) {
            nuclearSirenBlock.setNearestNuclearBomb(this);
        }
    }

    private Stream<BlockPos> getNearbySirens(ServerLevel world, int range) {
        PoiManager pointofinterestmanager = world.getPoiManager();
        return pointofinterestmanager.findAll((poiTypeHolder) -> poiTypeHolder.is(ACPOIRegistry.NUCLEAR_SIREN.getKey()), Predicates.alwaysTrue(), this.blockPosition(), range, PoiManager.Occupancy.ANY);
    }
}
