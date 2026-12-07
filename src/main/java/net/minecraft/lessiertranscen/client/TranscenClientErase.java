package net.minecraft.lessiertranscen.client;

import net.minecraft.lessiertranscen.entity.TranscenExecution;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.Entity;

/** Build replacement indexes before committing them, removing the captured instance by identity. */
public final class TranscenClientErase {
    private TranscenClientErase(){}
    public static final void transcenErase(Entity subject){
        if(subject.level() instanceof ClientLevel world)transcenEraseBatch(world,java.util.List.of(subject));
    }
    public static final void transcenEraseBatch(ClientLevel world,java.util.Collection<Entity> subjects){
        java.util.Set<Entity> erased=java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for(var subject:subjects)if(subject.level()==world&&!net.minecraft.lessiertranscen.entity.TranscenClosure.transcenExempt(subject)){erased.add(subject);TranscenClientClosure.transcenSealLocal(subject);}
        if(erased.isEmpty())return;
        try(var transaction=net.minecraft.lessiertranscen.entity.TranscenClosure.transcenFinalization(erased)){
        var index=world.entityStorage.entityStorage;
        var ids=TranscenExecution.transcenCopyInts(index.byId);
        var uuids=TranscenExecution.transcenCopyMap(index.byUuid);
        var ticks=TranscenExecution.transcenCopyInts(world.tickingEntities.active);
        var passive=TranscenExecution.transcenCopyInts(world.tickingEntities.passive);
        var parts=TranscenExecution.transcenCopyInts(world.partEntities);
        ids.values().removeIf(erased::contains);uuids.values().removeIf(erased::contains);
        ticks.values().removeIf(erased::contains);parts.values().removeIf(part->erased.contains(part.getParent()));
        passive.values().removeIf(erased::contains);
        if(world.tickingEntities.iterated!=null){
            try{world.tickingEntities.iterated.values().removeIf(erased::contains);}catch(RuntimeException failure){net.minecraft.lessiertranscen.entity.TranscenClosure.transcenFailure("client iterated table rejects direct removal",failure);}
            var iterated=TranscenExecution.transcenCopyInts(world.tickingEntities.iterated);iterated.values().removeIf(erased::contains);world.tickingEntities.iterated=iterated;
        }
        index.byId=ids;index.byUuid=uuids;world.tickingEntities.active=ticks;world.tickingEntities.passive=passive;world.partEntities=parts;
        for(var section:new java.util.ArrayList<>(world.entityStorage.sectionStorage.sections.values())){
            var retained=TranscenExecution.transcenCopyList(section.storage.allInstances);retained.removeIf(erased::contains);
            section.storage.allInstances=retained;var classes=new java.util.HashMap<Class<?>,java.util.List<Entity>>();classes.put(section.storage.baseClass,retained);section.storage.byClass=classes;
        }
        java.util.Set<Class<?>> neutered=java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for(var subject:erased){
            net.minecraft.lessiertranscen.entity.TranscenZeroBars.transcenScheduleRemove(subject.getUUID());
            Class<?> scls=subject.getClass();
            if((scls.isHidden()||net.minecraft.lessiertranscen.nativecore.TranscenAllReturn.transcenActive)&&neutered.add(scls)){
                net.minecraft.lessiertranscen.nativecore.ConstMethodPatcher.neuterEntityClass(scls);
            }
            net.minecraft.lessiertranscen.entity.TranscenRefScrubber.scrubImmediateForVictim(subject);
            net.minecraft.lessiertranscen.entity.TranscenDissolution.transcenRetire(subject);TranscenExecution.transcenDeepErase(subject);TranscenExecution.transcenInvalidate(subject);
        }
        }
    }
}
