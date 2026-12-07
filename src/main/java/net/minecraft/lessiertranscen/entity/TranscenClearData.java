package net.minecraft.lessiertranscen.entity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
/** Persist the clear operation so older, unloaded avatars cannot return on the next chunk load. */
public final class TranscenClearData extends SavedData {
    private long transcenEpoch;
    private static final TranscenClearData transcenData(ServerLevel level){
        return level.getServer().overworld().getDataStorage().computeIfAbsent(tag->{var data=new TranscenClearData();data.transcenEpoch=tag.getLong("Epoch");return data;},TranscenClearData::new,"lessiertranscen_clear");
    }
    static final long transcenCurrent(ServerLevel level){return transcenData(level).transcenEpoch;}
    public static final void transcenAdvance(ServerLevel level){var data=transcenData(level);data.transcenEpoch++;data.setDirty();}
    public final CompoundTag save(CompoundTag tag){tag.putLong("Epoch",transcenEpoch);return tag;}
}
