package com.example.lessiertranscen.entity;

import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.LargeFireball;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import net.minecraftforge.network.NetworkHooks;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;

public final class TranscenFireball extends LargeFireball {
    public TranscenFireball(EntityType<? extends LargeFireball> type,Level level){super(type,level);explosionPower=15;}
    protected boolean canHitEntity(Entity entity){return !(entity instanceof TranscenZombieAvatar)&&super.canHitEntity(entity);}
    protected void onHit(HitResult hit){
        java.util.List<LivingEntity> impacted=java.util.List.of();
        if(!level().isClientSide){
            LivingEntity direct=hit instanceof EntityHitResult entityHit && entityHit.getEntity() instanceof LivingEntity living ? living:null;
            impacted=level().getEntitiesOfClass(LivingEntity.class,new AABB(hit.getLocation(),hit.getLocation()).inflate(30),LivingEntity::isAlive);
            for(LivingEntity victim:impacted){
                if(victim instanceof TranscenZombieAvatar)continue;
                double d=victim.position().distanceTo(hit.getLocation());
                float damage=victim==direct?TranscenDamage.direct(TranscenDamage.currentHealth(victim)):TranscenDamage.splash(d,TranscenDamage.currentHealth(victim));
                if(damage>0){victim.invulnerableTime=0;TranscenDamage.apply(victim,TranscenDamage.source(level(),this,getOwner()),damage);victim.invulnerableTime=0;}
            }
        }
        super.onHit(hit); // Preserve vanilla direct-hit and explosion damage/terrain behavior.
        for(LivingEntity victim:impacted)TranscenBossSync.update(victim);
    }
    public Packet<ClientGamePacketListener> getAddEntityPacket(){return NetworkHooks.getEntitySpawningPacket(this);}
}
