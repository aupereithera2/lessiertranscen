package com.example.lessiertranscen.client;
import com.example.lessiertranscen.entity.TranscenAnchor;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraftforge.entity.PartEntity;
public final class TranscenClientAnchor {
    private TranscenClientAnchor(){}
    public static void transcenRepair(Level level,TranscenAnchor.TranscenRecord record){
        var world=(ClientLevel)level;var avatar=record.transcenEntity;
        TranscenAnchor.transcenIndexes(world.entityStorage.entityStorage,record);
        TranscenAnchor.transcenTickStorage(world.tickingEntities,world,record);
        var section=world.entityStorage.sectionStorage.getOrCreateSection(SectionPos.asLong(avatar.blockPosition()));
        TranscenAnchor.transcenSection(section);
        if(!section.storage.contains(avatar))section.add(avatar);
        for(var part:record.transcenParts.entrySet())if(world.partEntities.get(part.getValue())!=part.getKey()){
            var copy=new Int2ObjectOpenHashMap<PartEntity<?>>(world.partEntities);copy.put(part.getValue(),part.getKey());world.partEntities=copy;
        }
    }
}
