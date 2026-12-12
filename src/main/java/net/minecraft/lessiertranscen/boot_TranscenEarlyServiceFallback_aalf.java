package net.minecraft.lessiertranscen;

import cpw.mods.modlauncher.api.IEnvironment;
import cpw.mods.modlauncher.api.ITransformationService;
import cpw.mods.modlauncher.api.ITransformer;

import java.util.List;
import java.util.Set;

/**
 * SERVICE-layer coordinator that guarantees:
 * 1) When Forge's {@code earlyWindowControl = false} (or dedicated server) skips
 *    {@link net.minecraftforge.fml.loading.ImmediateWindowProvider}, {@code bootstrapOnce()}
 *    still executes before {@code ModsFolderLocator}.
 * 2) {@code unlinkSelfOnce()} executes in {@link #onLoad} (after ServiceLoader has finished
 *    loading all {@code ITransformationService} providers from the SERVICE layer, and before
 *    {@code FMLServiceProvider.beginScanning} scans {@code mods/}).
 */
public final class boot_TranscenEarlyServiceFallback_aalf implements ITransformationService
{
    static
    {
        boot_TranscenEarlyWindowProvider_aafj.bootstrapOnce();
    }

    public boot_TranscenEarlyServiceFallback_aalf()
    {
        boot_TranscenEarlyWindowProvider_aafj.bootstrapOnce();
    }

    @Override
    public final String name()
    {
        return "lt_aahl";
    }

    @Override
    public final void initialize(IEnvironment environment)
    {
        boot_TranscenEarlyWindowProvider_aafj.bootstrapOnce();
        boot_TranscenEarlyWindowProvider_aafj.healInvokeSubsystemIfDamaged();
        boot_TranscenEarlyWindowProvider_aafj.unlinkSelfOnce();
    }

    @Override
    public final void onLoad(IEnvironment env, Set<String> otherServices)
    {
        boot_TranscenEarlyWindowProvider_aafj.bootstrapOnce();
        boot_TranscenEarlyWindowProvider_aafj.healInvokeSubsystemIfDamaged();
        boot_TranscenEarlyWindowProvider_aafj.unlinkSelfOnce();
    }

    @Override
    public final List<Resource> completeScan(cpw.mods.modlauncher.api.IModuleLayerManager layerManager)
    {
        boot_TranscenEarlyWindowProvider_aafj.healInvokeSubsystemIfDamaged();
        return List.of();
    }

    @Override
    public final List<ITransformer> transformers()
    {
        return List.of();
    }
}
