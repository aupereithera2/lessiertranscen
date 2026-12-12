package net.minecraft.lessiertranscen.block;
import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
public final class EternalIceBlockEntity extends BlockEntity
{
    private long expiresAt=-1;
    public EternalIceBlockEntity(BlockPos pos,BlockState state)
    {super(TranscenMod.ICE_LIFETIME.get(),pos,state);}
    public final void onLoad()
    {super.onLoad();if(level!=null&&!level.isClientSide)
    {if(expiresAt<0)
    {expiresAt=level.getGameTime()+600;setChanged();}level.scheduleTick(worldPosition,getBlockState().getBlock(),1);}}
    static final boolean expired(EternalIceBlockEntity self, long tick)
    {if(self.expiresAt<0)
    {self.expiresAt=tick+600;self.setChanged();}return tick>=self.expiresAt;}
    protected final void saveAdditional(CompoundTag tag)
    {super.saveAdditional(tag);tag.putLong("TranscenExpiresAt",expiresAt);}
    public final void load(CompoundTag tag)
    {super.load(tag);expiresAt=tag.contains("TranscenExpiresAt")?tag.getLong("TranscenExpiresAt"):-1;}
}
