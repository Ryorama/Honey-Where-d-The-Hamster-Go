package com.ryorama.wthg.mixin.hamsters;

import com.github.alexmodguy.alexscaves.server.block.ACBlockRegistry;
import com.github.alexmodguy.alexscaves.server.block.blockentity.NuclearSirenBlockEntity;
import com.github.alexmodguy.alexscaves.server.block.poi.ACPOIRegistry;
import com.google.common.base.Predicates;
import com.llamalad7.mixinextras.sugar.Local;
import com.moulberry.mixinconstraints.annotations.IfModLoaded;
import com.ryorama.wthg.utils.IHamsterAccessor;
import com.ryorama.wthg.utils.Utils;
import com.starfish_studios.hamsters.entity.Hamster;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import software.bernie.geckolib.animatable.GeoEntity;

import java.util.stream.Stream;

@IfModLoaded("hamsters")
@Mixin(Hamster.class)
public abstract class HamsterMixin extends TamableAnimal implements GeoEntity {
    private static final EntityDataAccessor<Float> PUFF_TICKS;
    private static final EntityDataAccessor<Boolean> HAS_EATEN_NUKE;
    private static final EntityDataAccessor<Integer> NUKE_TIMER;

    protected HamsterMixin(EntityType<? extends TamableAnimal> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(at = @At("TAIL"), method = "defineSynchedData")
    protected void defineSynchedData(CallbackInfo ci) {
        this.entityData.define(PUFF_TICKS, 0f);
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

    @Inject(at = @At("TAIL"), method = "pickUpItem")
    protected void pickUpItem(ItemEntity itemEntity, CallbackInfo ci, @Local ItemStack stack) {
        if (!this.isSleeping() && this.getMainHandItem().isEmpty() && stack.getItem().equals(ACBlockRegistry.NUCLEAR_BOMB.get().asItem())) {
            this.onItemPickup(itemEntity);
            this.setItemSlot(EquipmentSlot.MAINHAND, stack);
            this.handDropChances[EquipmentSlot.MAINHAND.getIndex()] = 2.0F;
            this.take(itemEntity, stack.getCount());
            itemEntity.discard();
        }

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

    @Inject(at = @At("HEAD"), method = "mobInteract")
    public void mobInteract(Player player, InteractionHand interactionHand, CallbackInfoReturnable<InteractionResult> cir) {
        if (!this.level().isClientSide()) {
            if ((player.getItemInHand(interactionHand).is(Items.FLINT_AND_STEEL) || player.getItemInHand(interactionHand).is(Items.FIRE_CHARGE)) && this.getMainHandItem().is(ACBlockRegistry.NUCLEAR_BOMB.get().asItem())) {
                this.level().playSound(null, this.blockPosition(), SoundEvents.TNT_PRIMED, SoundSource.BLOCKS, 1.0F, 0.5F);
                this.setHasEatenNuke(true);
                this.setNukeTimer(0);
                this.entityData.set(PUFF_TICKS, 0.8F);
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

    static {
        PUFF_TICKS = SynchedEntityData.defineId(Hamster.class, EntityDataSerializers.FLOAT);
        HAS_EATEN_NUKE = SynchedEntityData.defineId(Hamster.class, EntityDataSerializers.BOOLEAN);
        NUKE_TIMER = SynchedEntityData.defineId(Hamster.class, EntityDataSerializers.INT);
    }
}
