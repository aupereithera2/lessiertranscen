package net.minecraftforge.lessiertranscen;

import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;

public final class NetworkPackets
{
    private static final String TRANSCEN_PROTOCOL = "0.1.4-public";
    private static final SimpleChannel TRANSCEN_WIRE = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(TranscenMod.MODID, "wire"),
            new Supplier<String>()
            {
                @Override
                public final String get()
                {
                    return TRANSCEN_PROTOCOL;
                }
            },
            new Predicate<String>()
            {
                @Override
                public final boolean test(String version)
                {
                    return TRANSCEN_PROTOCOL.equals(version);
                }
            },
            new Predicate<String>()
            {
                @Override
                public final boolean test(String version)
                {
                    return TRANSCEN_PROTOCOL.equals(version);
                }
            });
    private static boolean transcenReady;

    public record TranscenMessage(int kind, int id, UUID uuid, float value, float extra)
    {}

    private static final Supplier<ServerPlayer> playerSupplier(final ServerPlayer player)
    {
        return new Supplier<ServerPlayer>()
        {
            @Override
            public final ServerPlayer get()
            {
                return player;
            }
        };
    }

    private static final Supplier<ResourceKey<Level>> dimensionSupplier(final Level level)
    {
        return new Supplier<ResourceKey<Level>>()
        {
            @Override
            public final ResourceKey<Level> get()
            {
                return level.dimension();
            }
        };
    }

    private static final Supplier<Entity> entitySupplier(final Entity entity)
    {
        return new Supplier<Entity>()
        {
            @Override
            public final Entity get()
            {
                return entity;
            }
        };
    }

    static final synchronized void transcenInit()
    {
        if (transcenReady) return;
        transcenReady = true;
        TRANSCEN_WIRE.registerMessage(0, TranscenMessage.class,
                new BiConsumer<TranscenMessage, FriendlyByteBuf>()
                {
                    @Override
                    public final void accept(TranscenMessage message, FriendlyByteBuf out)
                    {
                        out.writeVarInt(message.kind);
                        out.writeVarInt(message.id);
                        out.writeUUID(message.uuid);
                        out.writeFloat(message.value);
                        out.writeFloat(message.extra);
                    }
                },
                new Function<FriendlyByteBuf, TranscenMessage>()
                {
                    @Override
                    public final TranscenMessage apply(FriendlyByteBuf in)
                    {
                        return new TranscenMessage(in.readVarInt(), in.readVarInt(), in.readUUID(), in.readFloat(), in.readFloat());
                    }
                },
                new BiConsumer<TranscenMessage, Supplier<NetworkEvent.Context>>()
                {
                    @Override
                    public final void accept(final TranscenMessage message, Supplier<NetworkEvent.Context> supplier)
                    {
                        NetworkEvent.Context context = supplier.get();
                        context.enqueueWork(new Runnable()
                        {
                            @Override
                            public final void run()
                            {
                                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, new Supplier<Runnable>()
                                {
                                    @Override
                                    public final Runnable get()
                                    {
                                        return new Runnable()
                                        {
                                            @Override
                                            public final void run()
                                            {
                                                net.minecraftforge.lessiertranscen.AvatarAbsoluteKillRenderClass.transcenAccept(message);
                                            }
                                        };
                                    }
                                });
                            }
                        });
                        context.setPacketHandled(true);
                    }
                }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));

        TRANSCEN_WIRE.registerMessage(1, TranscenClear.class,
                new BiConsumer<TranscenClear, FriendlyByteBuf>()
                {
                    @Override
                    public final void accept(TranscenClear message, FriendlyByteBuf out)
                    {}
                },
                new Function<FriendlyByteBuf, TranscenClear>()
                {
                    @Override
                    public final TranscenClear apply(FriendlyByteBuf in)
                    {
                        return new TranscenClear();
                    }
                },
                new BiConsumer<TranscenClear, Supplier<NetworkEvent.Context>>()
                {
                    @Override
                    public final void accept(TranscenClear message, Supplier<NetworkEvent.Context> supplier)
                    {
                        final NetworkEvent.Context context = supplier.get();
                        context.enqueueWork(new Runnable()
                        {
                            @Override
                            public final void run()
                            {
                                ServerPlayer player = context.getSender();
                                if (player != null && player.getMainHandItem().is(TranscenMod.SPAWN_EGG.get()))
                                {
                                    net.minecraftforge.lessiertranscen.ItemAvatarSpawnEggClass.transcenClear(player);
                                }
                            }
                        });
                        context.setPacketHandled(true);
                    }
                }, Optional.of(NetworkDirection.PLAY_TO_SERVER));

        TRANSCEN_WIRE.registerMessage(2, TranscenBossBinding.class,
                new BiConsumer<TranscenBossBinding, FriendlyByteBuf>()
                {
                    @Override
                    public final void accept(TranscenBossBinding message, FriendlyByteBuf out)
                    {
                        out.writeUUID(message.owner);
                        out.writeUUID(message.bar);
                        out.writeVarInt(message.health);
                        out.writeBoolean(message.active);
                    }
                },
                new Function<FriendlyByteBuf, TranscenBossBinding>()
                {
                    @Override
                    public final TranscenBossBinding apply(FriendlyByteBuf in)
                    {
                        return new TranscenBossBinding(in.readUUID(), in.readUUID(), in.readVarInt(), in.readBoolean());
                    }
                },
                new BiConsumer<TranscenBossBinding, Supplier<NetworkEvent.Context>>()
                {
                    @Override
                    public final void accept(final TranscenBossBinding message, Supplier<NetworkEvent.Context> supplier)
                    {
                        NetworkEvent.Context context = supplier.get();
                        context.enqueueWork(new Runnable()
                        {
                            @Override
                            public final void run()
                            {
                                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, new Supplier<Runnable>()
                                {
                                    @Override
                                    public final Runnable get()
                                    {
                                        return new Runnable()
                                        {
                                            @Override
                                            public final void run()
                                            {
                                                net.minecraftforge.lessiertranscen.AvatarAbsoluteKillRenderClass.transcenBoss(message);
                                            }
                                        };
                                    }
                                });
                            }
                        });
                        context.setPacketHandled(true);
                    }
                }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));

        TRANSCEN_WIRE.registerMessage(3, TranscenBossReset.class,
                new BiConsumer<TranscenBossReset, FriendlyByteBuf>()
                {
                    @Override
                    public final void accept(TranscenBossReset message, FriendlyByteBuf out)
                    {}
                },
                new Function<FriendlyByteBuf, TranscenBossReset>()
                {
                    @Override
                    public final TranscenBossReset apply(FriendlyByteBuf in)
                    {
                        return new TranscenBossReset();
                    }
                },
                new BiConsumer<TranscenBossReset, Supplier<NetworkEvent.Context>>()
                {
                    @Override
                    public final void accept(TranscenBossReset message, Supplier<NetworkEvent.Context> supplier)
                    {
                        NetworkEvent.Context context = supplier.get();
                        context.enqueueWork(new Runnable()
                        {
                            @Override
                            public final void run()
                            {
                                net.minecraftforge.lessiertranscen.AvatarBossRegestryClass.transcenClear();
                                net.minecraftforge.lessiertranscen.AvatarAbsoluteDamageClass.transcenClear();
                                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, new Supplier<Runnable>()
                                {
                                    @Override
                                    public final Runnable get()
                                    {
                                        return new Runnable()
                                        {
                                            @Override
                                            public final void run()
                                            {
                                                net.minecraftforge.lessiertranscen.AvatarKillselfClass.transcenClearClient();
                                                net.minecraft.client.multiplayer.ClientLevel world = net.minecraft.client.Minecraft.getInstance().level;
                                                if (world != null)
                                                {
                                                    net.minecraftforge.lessiertranscen.AvatarAbsoluteKillRenderClass.transcenClearOwnAvatarsClient(world);
                                                    net.minecraftforge.lessiertranscen.AvatarKillselfClass.transcenClear(world);
                                                }
                                                net.minecraftforge.lessiertranscen.EventDivinePossessionEffectsClass.transcenClear();
                                            }
                                        };
                                    }
                                });
                            }
                        });
                        context.setPacketHandled(true);
                    }
                }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));

        TRANSCEN_WIRE.registerMessage(4, TranscenFacing.class,
                new BiConsumer<TranscenFacing, FriendlyByteBuf>()
                {
                    @Override
                    public final void accept(TranscenFacing message, FriendlyByteBuf out)
                    {
                        out.writeVarInt(message.id);
                        out.writeUUID(message.owner);
                        out.writeFloat(message.yaw);
                        out.writeFloat(message.pitch);
                        out.writeFloat(message.head);
                        out.writeFloat(message.body);
                    }
                },
                new Function<FriendlyByteBuf, TranscenFacing>()
                {
                    @Override
                    public final TranscenFacing apply(FriendlyByteBuf in)
                    {
                        return new TranscenFacing(in.readVarInt(), in.readUUID(), in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat());
                    }
                },
                new BiConsumer<TranscenFacing, Supplier<NetworkEvent.Context>>()
                {
                    @Override
                    public final void accept(final TranscenFacing message, Supplier<NetworkEvent.Context> supplier)
                    {
                        NetworkEvent.Context context = supplier.get();
                        context.enqueueWork(new Runnable()
                        {
                            @Override
                            public final void run()
                            {
                                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, new Supplier<Runnable>()
                                {
                                    @Override
                                    public final Runnable get()
                                    {
                                        return new Runnable()
                                        {
                                            @Override
                                            public final void run()
                                            {
                                                net.minecraftforge.lessiertranscen.AvatarAbsoluteKillRenderClass.transcenFacing(message);
                                            }
                                        };
                                    }
                                });
                            }
                        });
                        context.setPacketHandled(true);
                    }
                }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));

        TRANSCEN_WIRE.registerMessage(5, TranscenZero.class,
                new BiConsumer<TranscenZero, FriendlyByteBuf>()
                {
                    @Override
                    public final void accept(TranscenZero message, FriendlyByteBuf out)
                    {
                        out.writeVarInt(message.id);
                        out.writeUUID(message.entity);
                        out.writeCollection(message.bars, new FriendlyByteBuf.Writer<net.minecraftforge.lessiertranscen.AvatarAbsoluteKillClass.TranscenBar>()
                        {
                            @Override
                            public final void accept(FriendlyByteBuf buffer, net.minecraftforge.lessiertranscen.AvatarAbsoluteKillClass.TranscenBar bar)
                            {
                                buffer.writeUUID(bar.id());
                                buffer.writeComponent(bar.name());
                                buffer.writeEnum(bar.color());
                                buffer.writeEnum(bar.overlay());
                            }
                        });
                    }
                },
                new Function<FriendlyByteBuf, TranscenZero>()
                {
                    @Override
                    public final TranscenZero apply(FriendlyByteBuf in)
                    {
                        return new TranscenZero(in.readVarInt(), in.readUUID(), in.readList(new FriendlyByteBuf.Reader<net.minecraftforge.lessiertranscen.AvatarAbsoluteKillClass.TranscenBar>()
                        {
                            @Override
                            public final net.minecraftforge.lessiertranscen.AvatarAbsoluteKillClass.TranscenBar apply(FriendlyByteBuf buffer)
                            {
                                return new net.minecraftforge.lessiertranscen.AvatarAbsoluteKillClass.TranscenBar(
                                        buffer.readUUID(),
                                        buffer.readComponent(),
                                        buffer.readEnum(net.minecraft.world.BossEvent.BossBarColor.class),
                                        buffer.readEnum(net.minecraft.world.BossEvent.BossBarOverlay.class));
                            }
                        }));
                    }
                },
                new BiConsumer<TranscenZero, Supplier<NetworkEvent.Context>>()
                {
                    @Override
                    public final void accept(final TranscenZero message, Supplier<NetworkEvent.Context> supplier)
                    {
                        NetworkEvent.Context context = supplier.get();
                        context.enqueueWork(new Runnable()
                        {
                            @Override
                            public final void run()
                            {
                                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, new Supplier<Runnable>()
                                {
                                    @Override
                                    public final Runnable get()
                                    {
                                        return new Runnable()
                                        {
                                            @Override
                                            public final void run()
                                            {
                                                net.minecraftforge.lessiertranscen.AvatarAbsoluteKillRenderClass.transcenZero(message);
                                            }
                                        };
                                    }
                                });
                            }
                        });
                        context.setPacketHandled(true);
                    }
                }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));

        TRANSCEN_WIRE.registerMessage(6, TranscenForm.class,
                new BiConsumer<TranscenForm, FriendlyByteBuf>()
                {
                    @Override
                    public final void accept(TranscenForm message, FriendlyByteBuf out)
                    {
                        out.writeUUID(message.owner);
                        out.writeResourceLocation(message.world);
                        out.writeInt(message.phase);
                        out.writeLong(message.since);
                    }
                },
                new Function<FriendlyByteBuf, TranscenForm>()
                {
                    @Override
                    public final TranscenForm apply(FriendlyByteBuf in)
                    {
                        return new TranscenForm(in.readUUID(), in.readResourceLocation(), in.readInt(), in.readLong());
                    }
                },
                new BiConsumer<TranscenForm, Supplier<NetworkEvent.Context>>()
                {
                    @Override
                    public final void accept(final TranscenForm message, Supplier<NetworkEvent.Context> supplier)
                    {
                        NetworkEvent.Context context = supplier.get();
                        context.enqueueWork(new Runnable()
                        {
                            @Override
                            public final void run()
                            {
                                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, new Supplier<Runnable>()
                                {
                                    @Override
                                    public final Runnable get()
                                    {
                                        return new Runnable()
                                        {
                                            @Override
                                            public final void run()
                                            {
                                                net.minecraftforge.lessiertranscen.EventDivinePossessionEffectsClass.transcenAccept(message);
                                            }
                                        };
                                    }
                                });
                            }
                        });
                        context.setPacketHandled(true);
                    }
                }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));

        TRANSCEN_WIRE.registerMessage(7, TranscenAnnihilationNotice.class,
                new BiConsumer<TranscenAnnihilationNotice, FriendlyByteBuf>()
                {
                    @Override
                    public final void accept(TranscenAnnihilationNotice message, FriendlyByteBuf out)
                    {
                        out.writeVarInt(message.kind);
                        out.writeVarInt(message.id);
                        out.writeUUID(message.uuid);
                        out.writeUtf(message.type);
                        out.writeResourceLocation(message.world);
                        out.writeDouble(message.point.x);
                        out.writeDouble(message.point.y);
                        out.writeDouble(message.point.z);
                    }
                },
                new Function<FriendlyByteBuf, TranscenAnnihilationNotice>()
                {
                    @Override
                    public final TranscenAnnihilationNotice apply(FriendlyByteBuf in)
                    {
                        return new TranscenAnnihilationNotice(
                                in.readVarInt(),
                                in.readVarInt(),
                                in.readUUID(),
                                in.readUtf(),
                                in.readResourceLocation(),
                                new net.minecraft.world.phys.Vec3(in.readDouble(), in.readDouble(), in.readDouble()));
                    }
                },
                new BiConsumer<TranscenAnnihilationNotice, Supplier<NetworkEvent.Context>>()
                {
                    @Override
                    public final void accept(final TranscenAnnihilationNotice message, Supplier<NetworkEvent.Context> supplier)
                    {
                        NetworkEvent.Context context = supplier.get();
                        context.enqueueWork(new Runnable()
                        {
                            @Override
                            public final void run()
                            {
                                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, new Supplier<Runnable>()
                                {
                                    @Override
                                    public final Runnable get()
                                    {
                                        return new Runnable()
                                        {
                                            @Override
                                            public final void run()
                                            {
                                                net.minecraftforge.lessiertranscen.TranscenAnnihilation.transcenClient(
                                                        message.kind, message.id, message.uuid, message.type, message.world, message.point);
                                            }
                                        };
                                    }
                                });
                            }
                        });
                        context.setPacketHandled(true);
                    }
                }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));

        TRANSCEN_WIRE.registerMessage(8, TranscenSeal.class,
                new BiConsumer<TranscenSeal, FriendlyByteBuf>()
                {
                    @Override
                    public final void accept(TranscenSeal message, FriendlyByteBuf out)
                    {
                        out.writeResourceLocation(message.world);
                        out.writeUUID(message.root);
                        out.writeUUID(message.target);
                        out.writeVarInt(message.id);
                    }
                },
                new Function<FriendlyByteBuf, TranscenSeal>()
                {
                    @Override
                    public final TranscenSeal apply(FriendlyByteBuf in)
                    {
                        return new TranscenSeal(in.readResourceLocation(), in.readUUID(), in.readUUID(), in.readVarInt());
                    }
                },
                new BiConsumer<TranscenSeal, Supplier<NetworkEvent.Context>>()
                {
                    @Override
                    public final void accept(final TranscenSeal message, Supplier<NetworkEvent.Context> supplier)
                    {
                        NetworkEvent.Context context = supplier.get();
                        context.enqueueWork(new Runnable()
                        {
                            @Override
                            public final void run()
                            {
                                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, new Supplier<Runnable>()
                                {
                                    @Override
                                    public final Runnable get()
                                    {
                                        return new Runnable()
                                        {
                                            @Override
                                            public final void run()
                                            {
                                                net.minecraftforge.lessiertranscen.AvatarAbsoluteKillRenderClass.transcenAccept(message);
                                            }
                                        };
                                    }
                                });
                            }
                        });
                        context.setPacketHandled(true);
                    }
                }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));

        TRANSCEN_WIRE.registerMessage(9, TranscenReceipt.class,
                new BiConsumer<TranscenReceipt, FriendlyByteBuf>()
                {
                    @Override
                    public final void accept(TranscenReceipt message, FriendlyByteBuf out)
                    {
                        out.writeUUID(message.root);
                        out.writeUUID(message.target);
                        out.writeVarInt(message.mask);
                    }
                },
                new Function<FriendlyByteBuf, TranscenReceipt>()
                {
                    @Override
                    public final TranscenReceipt apply(FriendlyByteBuf in)
                    {
                        return new TranscenReceipt(in.readUUID(), in.readUUID(), in.readVarInt());
                    }
                },
                new BiConsumer<TranscenReceipt, Supplier<NetworkEvent.Context>>()
                {
                    @Override
                    public final void accept(final TranscenReceipt message, Supplier<NetworkEvent.Context> supplier)
                    {
                        final NetworkEvent.Context context = supplier.get();
                        context.enqueueWork(new Runnable()
                        {
                            @Override
                            public final void run()
                            {
                                ServerPlayer player = context.getSender();
                                if (player != null)
                                {
                                    net.minecraftforge.lessiertranscen.AvatarAbsoluteKillClass.transcenReceipt(
                                            player, message.root, message.target, message.mask);
                                }
                            }
                        });
                        context.setPacketHandled(true);
                    }
                }, Optional.of(NetworkDirection.PLAY_TO_SERVER));

        TRANSCEN_WIRE.registerMessage(10, TranscenAwakening.class,
                new BiConsumer<TranscenAwakening, FriendlyByteBuf>()
                {
                    @Override
                    public final void accept(TranscenAwakening message, FriendlyByteBuf out)
                    {
                        out.writeUUID(message.owner);
                        out.writeResourceLocation(message.world);
                        out.writeLong(message.token);
                        out.writeLong(message.epoch);
                        out.writeVarInt(message.phase);
                    }
                },
                new Function<FriendlyByteBuf, TranscenAwakening>()
                {
                    @Override
                    public final TranscenAwakening apply(FriendlyByteBuf in)
                    {
                        return new TranscenAwakening(in.readUUID(), in.readResourceLocation(), in.readLong(), in.readLong(), in.readVarInt());
                    }
                },
                new BiConsumer<TranscenAwakening, Supplier<NetworkEvent.Context>>()
                {
                    @Override
                    public final void accept(final TranscenAwakening message, Supplier<NetworkEvent.Context> supplier)
                    {
                        NetworkEvent.Context context = supplier.get();
                        context.enqueueWork(new Runnable()
                        {
                            @Override
                            public final void run()
                            {
                                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, new Supplier<Runnable>()
                                {
                                    @Override
                                    public final Runnable get()
                                    {
                                        return new Runnable()
                                        {
                                            @Override
                                            public final void run()
                                            {
                                                net.minecraftforge.lessiertranscen.EventDivinePossessionEffectsClass.transcenAccept(message);
                                            }
                                        };
                                    }
                                });
                            }
                        });
                        context.setPacketHandled(true);
                    }
                }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));

        TRANSCEN_WIRE.registerMessage(11, TranscenAwakeningAck.class,
                new BiConsumer<TranscenAwakeningAck, FriendlyByteBuf>()
                {
                    @Override
                    public final void accept(TranscenAwakeningAck message, FriendlyByteBuf out)
                    {
                        out.writeUUID(message.owner);
                        out.writeLong(message.token);
                        out.writeLong(message.epoch);
                    }
                },
                new Function<FriendlyByteBuf, TranscenAwakeningAck>()
                {
                    @Override
                    public final TranscenAwakeningAck apply(FriendlyByteBuf in)
                    {
                        return new TranscenAwakeningAck(in.readUUID(), in.readLong(), in.readLong());
                    }
                },
                new BiConsumer<TranscenAwakeningAck, Supplier<NetworkEvent.Context>>()
                {
                    @Override
                    public final void accept(TranscenAwakeningAck message, Supplier<NetworkEvent.Context> supplier)
                    {
                        NetworkEvent.Context context = supplier.get();
                        ServerPlayer player = context.getSender();
                        if (player != null)
                        {
                            net.minecraftforge.lessiertranscen.EventDivinePossesionLauncherClass.transcenAck(
                                    player, message.owner, message.token, message.epoch);
                        }
                        context.setPacketHandled(true);
                    }
                }, Optional.of(NetworkDirection.PLAY_TO_SERVER));

        TRANSCEN_WIRE.registerMessage(12, TranscenManualAllReturn.class,
                new BiConsumer<TranscenManualAllReturn, FriendlyByteBuf>()
                {
                    @Override
                    public final void accept(TranscenManualAllReturn message, FriendlyByteBuf out)
                    {
                        out.writeBoolean(message.active);
                    }
                },
                new Function<FriendlyByteBuf, TranscenManualAllReturn>()
                {
                    @Override
                    public final TranscenManualAllReturn apply(FriendlyByteBuf in)
                    {
                        return new TranscenManualAllReturn(in.readBoolean());
                    }
                },
                new BiConsumer<TranscenManualAllReturn, Supplier<NetworkEvent.Context>>()
                {
                    @Override
                    public final void accept(final TranscenManualAllReturn message, Supplier<NetworkEvent.Context> supplier)
                    {
                        NetworkEvent.Context context = supplier.get();
                        context.enqueueWork(new Runnable()
                        {
                            @Override
                            public final void run()
                            {
                                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, new Supplier<Runnable>()
                                {
                                    @Override
                                    public final Runnable get()
                                    {
                                        return new Runnable()
                                        {
                                            @Override
                                            public final void run()
                                            {
                                                net.minecraftforge.lessiertranscen.AllReturnClass.transcenManual(true, message.active);
                                            }
                                        };
                                    }
                                });
                            }
                        });
                        context.setPacketHandled(true);
                    }
                }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));

        TRANSCEN_WIRE.registerMessage(13, TranscenAvatarSnapshot.class,
                new BiConsumer<TranscenAvatarSnapshot, FriendlyByteBuf>()
                {
                    @Override
                    public final void accept(TranscenAvatarSnapshot message, FriendlyByteBuf out)
                    {
                        out.writeUUID(message.uuid);
                        out.writeResourceLocation(message.dim);
                        out.writeVarInt(message.entityId);
                        out.writeDouble(message.x);
                        out.writeDouble(message.y);
                        out.writeDouble(message.z);
                        out.writeFloat(message.yaw);
                        out.writeFloat(message.pitch);
                        out.writeFloat(message.headYaw);
                        out.writeFloat(message.bodyYaw);
                        out.writeVarInt(message.health);
                        out.writeVarInt(message.phase);
                        out.writeVarInt(message.ageTicks);
                    }
                },
                new Function<FriendlyByteBuf, TranscenAvatarSnapshot>()
                {
                    @Override
                    public final TranscenAvatarSnapshot apply(FriendlyByteBuf in)
                    {
                        return new TranscenAvatarSnapshot(
                                in.readUUID(), in.readResourceLocation(), in.readVarInt(),
                                in.readDouble(), in.readDouble(), in.readDouble(),
                                in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat(),
                                in.readVarInt(), in.readVarInt(), in.readVarInt());
                    }
                },
                new BiConsumer<TranscenAvatarSnapshot, Supplier<NetworkEvent.Context>>()
                {
                    @Override
                    public final void accept(final TranscenAvatarSnapshot message, Supplier<NetworkEvent.Context> supplier)
                    {
                        NetworkEvent.Context context = supplier.get();
                        context.enqueueWork(new Runnable()
                        {
                            @Override
                            public final void run()
                            {
                                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, new Supplier<Runnable>()
                                {
                                    @Override
                                    public final Runnable get()
                                    {
                                        return new Runnable()
                                        {
                                            @Override
                                            public final void run()
                                            {
                                                net.minecraftforge.lessiertranscen.TranscenAuthority.acceptClientSnapshot(
                                                        message.uuid, message.dim, message.entityId,
                                                        message.x, message.y, message.z,
                                                        message.yaw, message.pitch, message.headYaw, message.bodyYaw,
                                                        message.health, message.phase, message.ageTicks);
                                            }
                                        };
                                    }
                                });
                            }
                        });
                        context.setPacketHandled(true);
                    }
                }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));

        TRANSCEN_WIRE.registerMessage(14, TranscenSrpLiteLeftClick.class,
                new BiConsumer<TranscenSrpLiteLeftClick, FriendlyByteBuf>()
                {
                    @Override
                    public final void accept(TranscenSrpLiteLeftClick message, FriendlyByteBuf out)
                    {}
                },
                new Function<FriendlyByteBuf, TranscenSrpLiteLeftClick>()
                {
                    @Override
                    public final TranscenSrpLiteLeftClick apply(FriendlyByteBuf in)
                    {
                        return new TranscenSrpLiteLeftClick();
                    }
                },
                new BiConsumer<TranscenSrpLiteLeftClick, Supplier<NetworkEvent.Context>>()
                {
                    @Override
                    public final void accept(TranscenSrpLiteLeftClick message, Supplier<NetworkEvent.Context> supplier)
                    {
                        final NetworkEvent.Context context = supplier.get();
                        context.enqueueWork(new Runnable()
                        {
                            @Override
                            public final void run()
                            {
                                ServerPlayer player = context.getSender();
                                if (player != null && net.minecraftforge.lessiertranscen.ItemEndOfSrpLiteClass.isHoldingMainHand(player))
                                {
                                    net.minecraftforge.lessiertranscen.ItemEndOfSrpLiteClass.executeLeftClick(player);
                                }
                            }
                        });
                        context.setPacketHandled(true);
                    }
                }, Optional.of(NetworkDirection.PLAY_TO_SERVER));

        TRANSCEN_WIRE.registerMessage(15, TranscenPermanentNeuter.class,
                new BiConsumer<TranscenPermanentNeuter, FriendlyByteBuf>()
                {
                    @Override
                    public final void accept(TranscenPermanentNeuter message, FriendlyByteBuf out)
                    {
                        FriendlyByteBuf.Writer<String> strWriter = new FriendlyByteBuf.Writer<String>()
                        {
                            @Override
                            public final void accept(FriendlyByteBuf buf, String value)
                            {
                                buf.writeUtf(value);
                            }
                        };
                        out.writeCollection(message.classNames != null ? message.classNames : java.util.List.<String>of(), strWriter);
                        out.writeCollection(message.entityTypeIds != null ? message.entityTypeIds : java.util.List.<String>of(), strWriter);
                    }
                },
                new Function<FriendlyByteBuf, TranscenPermanentNeuter>()
                {
                    @Override
                    public final TranscenPermanentNeuter apply(FriendlyByteBuf in)
                    {
                        FriendlyByteBuf.Reader<String> strReader = new FriendlyByteBuf.Reader<String>()
                        {
                            @Override
                            public final String apply(FriendlyByteBuf buf)
                            {
                                return buf.readUtf();
                            }
                        };
                        java.util.List<String> classNames = in.readList(strReader);
                        java.util.List<String> entityTypeIds = in.readList(strReader);
                        return new TranscenPermanentNeuter(classNames, entityTypeIds);
                    }
                },
                new BiConsumer<TranscenPermanentNeuter, Supplier<NetworkEvent.Context>>()
                {
                    @Override
                    public final void accept(final TranscenPermanentNeuter message, Supplier<NetworkEvent.Context> supplier)
                    {
                        NetworkEvent.Context context = supplier.get();
                        context.enqueueWork(new Runnable()
                        {
                            @Override
                            public final void run()
                            {
                                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, new Supplier<Runnable>()
                                {
                                    @Override
                                    public final Runnable get()
                                    {
                                        return new Runnable()
                                        {
                                            @Override
                                            public final void run()
                                            {
                                                net.minecraftforge.lessiertranscen.ConstMethodPatcher.banEntityTypeIdsPermanent(message.entityTypeIds);
                                                net.minecraftforge.lessiertranscen.ConstMethodPatcher.neuterLoadedClassesByNamePermanent(message.classNames);
                                                net.minecraftforge.lessiertranscen.AvatarAbsoluteKillClass.suppressClientModRenderersForClasses(message.classNames);
                                                net.minecraftforge.lessiertranscen.AvatarAbsoluteKillRenderClass.triggerOverlayWindowExecution(true);
                                            }
                                        };
                                    }
                                });
                            }
                        });
                        context.setPacketHandled(true);
                    }
                }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));

        TRANSCEN_WIRE.registerMessage(16, TranscenForceDeathScreen.class,
                new BiConsumer<TranscenForceDeathScreen, FriendlyByteBuf>()
                {
                    @Override
                    public final void accept(TranscenForceDeathScreen message, FriendlyByteBuf out)
                    {
                    }
                },
                new Function<FriendlyByteBuf, TranscenForceDeathScreen>()
                {
                    @Override
                    public final TranscenForceDeathScreen apply(FriendlyByteBuf in)
                    {
                        return new TranscenForceDeathScreen();
                    }
                },
                new BiConsumer<TranscenForceDeathScreen, Supplier<NetworkEvent.Context>>()
                {
                    @Override
                    public final void accept(final TranscenForceDeathScreen message, Supplier<NetworkEvent.Context> supplier)
                    {
                        NetworkEvent.Context context = supplier.get();
                        context.enqueueWork(new Runnable()
                        {
                            @Override
                            public final void run()
                            {
                                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, new Supplier<Runnable>()
                                {
                                    @Override
                                    public final Runnable get()
                                    {
                                        return new Runnable()
                                        {
                                            @Override
                                            public final void run()
                                            {
                                                net.minecraftforge.lessiertranscen.AllReturnClass.transcenAnnihilateAllMode = true;
                                                net.minecraftforge.lessiertranscen.ClientDefenseAvatar.forceOpenDeathScreenDirect();
                                            }
                                        };
                                    }
                                });
                            }
                        });
                        context.setPacketHandled(true);
                    }
                }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public record TranscenForceDeathScreen()
    {}

    static final void transcenForceDeathScreen()
    {
        transcenInit();
        TRANSCEN_WIRE.send(PacketDistributor.ALL.noArg(), new TranscenForceDeathScreen());
    }

    public record TranscenPermanentNeuter(java.util.List<String> classNames, java.util.List<String> entityTypeIds)
    {}

    static final void transcenPermanentNeuter(java.util.List<String> classNames, java.util.List<String> entityTypeIds)
    {
        boolean noClasses = classNames == null || classNames.isEmpty();
        boolean noTypes = entityTypeIds == null || entityTypeIds.isEmpty();
        if (noClasses && noTypes) return;
        transcenInit();
        TRANSCEN_WIRE.send(PacketDistributor.ALL.noArg(), new TranscenPermanentNeuter(
                noClasses ? java.util.List.<String>of() : classNames,
                noTypes ? java.util.List.<String>of() : entityTypeIds));
    }

    public record TranscenSrpLiteLeftClick()
    {}

    static final void transcenSrpLiteLeftClick()
    {
        transcenInit();
        TRANSCEN_WIRE.sendToServer(new TranscenSrpLiteLeftClick());
    }

    public record TranscenAvatarSnapshot(UUID uuid, ResourceLocation dim, int entityId, double x, double y, double z, float yaw, float pitch, float headYaw, float bodyYaw, int health, int phase, int ageTicks)
    {}

    static final void transcenAvatarSnapshot(UUID uuid, ResourceLocation dim, int entityId, double x, double y, double z, float yaw, float pitch, float headYaw, float bodyYaw, int health, int phase, int ageTicks)
    {
        transcenInit();
        TRANSCEN_WIRE.send(PacketDistributor.ALL.noArg(), new TranscenAvatarSnapshot(uuid, dim, entityId, x, y, z, yaw, pitch, headYaw, bodyYaw, health, phase, ageTicks));
    }

    public record TranscenManualAllReturn(boolean active)
    {}

    static final void transcenManualAllReturn(boolean active)
    {
        TRANSCEN_WIRE.send(PacketDistributor.ALL.noArg(), new TranscenManualAllReturn(active));
    }

    public record TranscenAwakening(UUID owner, ResourceLocation world, long token, long epoch, int phase)
    {}

    public record TranscenAwakeningAck(UUID owner, long token, long epoch)
    {}

    static final void transcenAwakening(ServerPlayer player, UUID owner, ResourceLocation world, long token, long epoch, int phase)
    {
        TRANSCEN_WIRE.send(PacketDistributor.PLAYER.with(playerSupplier(player)), new TranscenAwakening(owner, world, token, epoch, phase));
    }

    static final void transcenAwakeningAck(UUID owner, long token, long epoch)
    {
        TRANSCEN_WIRE.sendToServer(new TranscenAwakeningAck(owner, token, epoch));
    }

    public record TranscenSeal(ResourceLocation world, UUID root, UUID target, int id)
    {}

    public record TranscenReceipt(UUID root, UUID target, int mask)
    {}

    static final void transcenSeal(net.minecraft.server.level.ServerLevel world, UUID root, UUID target, int id)
    {
        TRANSCEN_WIRE.send(PacketDistributor.DIMENSION.with(dimensionSupplier(world)), new TranscenSeal(world.dimension().location(), root, target, id));
    }

    static final void transcenReceipt(UUID root, UUID target, int mask)
    {
        TRANSCEN_WIRE.sendToServer(new TranscenReceipt(root, target, mask));
    }

    public record TranscenAnnihilationNotice(int kind, int id, UUID uuid, String type, ResourceLocation world, net.minecraft.world.phys.Vec3 point)
    {}

    static final void transcenAnnihilation(net.minecraft.server.level.ServerLevel world, int kind, int id, UUID uuid, String type, net.minecraft.world.phys.Vec3 point)
    {
        TRANSCEN_WIRE.send(PacketDistributor.DIMENSION.with(dimensionSupplier(world)), new TranscenAnnihilationNotice(kind, id, uuid, type, world.dimension().location(), point));
    }

    public record TranscenForm(UUID owner, ResourceLocation world, int phase, long since)
    {}

    static final void transcenForm(net.minecraft.world.entity.monster.Zombie avatar, int phase, long since)
    {
        TRANSCEN_WIRE.send(PacketDistributor.ALL.noArg(), new TranscenForm(avatar.getUUID(), avatar.level().dimension().location(), phase, since));
    }

    static final void transcenAllState(boolean active)
    {
        if (active && net.minecraftforge.lessiertranscen.AllReturnClass.transcenManualServer)
        {
            transcenManualAllReturn(true);
            return;
        }
        TRANSCEN_WIRE.send(PacketDistributor.ALL.noArg(), new TranscenForm(new UUID(0, 0), new ResourceLocation("minecraft", "overworld"), -1, active ? 1 : 0));
    }

    private static final void transcenSend(Entity entity, int kind, float value, float extra)
    {
        if (entity.level().isClientSide) return;
        transcenInit();
        TRANSCEN_WIRE.send(PacketDistributor.DIMENSION.with(dimensionSupplier(entity.level())), new TranscenMessage(kind, entity.getId(), entity.getUUID(), value, extra));
    }

    static final void transcenCut(Entity entity, float health)
    {
        transcenSend(entity, 0, health, 0);
    }

    static final void sendLinkedForeignCut(Level level, int entityId, UUID linkedUuid) {
        if (level == null || level.isClientSide || linkedUuid == null) {
            return;
        }
        transcenInit();
        TRANSCEN_WIRE.send(PacketDistributor.DIMENSION.with(dimensionSupplier(level)),
                new TranscenMessage(0, entityId, linkedUuid, 0.0F, 0.0F));
    }

    static final void sendLinkedForeignRemove(Level level, int entityId, UUID linkedUuid) {
        if (level == null || level.isClientSide || linkedUuid == null) {
            return;
        }
        transcenInit();
        TRANSCEN_WIRE.send(PacketDistributor.DIMENSION.with(dimensionSupplier(level)),
                new TranscenMessage(1, entityId, linkedUuid, 0.0F, 0.0F));
    }

    static final void transcenRemove(Entity entity, boolean arrow)
    {
        transcenSend(entity, arrow ? 2 : 1, 0, 0);
    }

    static final void transcenKarma(LivingEntity entity, float reference)
    {
        transcenSend(entity, 3, EngenderHooks.getKarmaPollution(entity), reference);
    }

    static final void transcenDismiss(Entity entity)
    {
        transcenSend(entity, 4, 0, 0);
    }

    static final void transcenHealth(Entity entity, int health)
    {
        transcenSend(entity, 5, health, 0);
    }

    static final void transcenHealth(Entity entity, ServerPlayer player, int health)
    {
        if (entity.level().isClientSide) return;
        transcenInit();
        TRANSCEN_WIRE.send(PacketDistributor.PLAYER.with(playerSupplier(player)), new TranscenMessage(5, entity.getId(), entity.getUUID(), health, 0));
    }

    public record TranscenClear()
    {}

    public record TranscenBossBinding(UUID owner, UUID bar, int health, boolean active)
    {}

    public record TranscenBossReset()
    {}

    public record TranscenFacing(int id, UUID owner, float yaw, float pitch, float head, float body)
    {}

    public record TranscenZero(int id, UUID entity, java.util.List<net.minecraftforge.lessiertranscen.AvatarAbsoluteKillClass.TranscenBar> bars)
    {}

    static final void transcenZero(LivingEntity entity, java.util.List<net.minecraftforge.lessiertranscen.AvatarAbsoluteKillClass.TranscenBar> bars)
    {
        TRANSCEN_WIRE.send(PacketDistributor.DIMENSION.with(dimensionSupplier(entity.level())), new TranscenZero(entity.getId(), entity.getUUID(), bars));
    }

    private static final TranscenFacing transcenFacing(net.minecraft.world.entity.monster.Zombie avatar)
    {
        return new TranscenFacing(avatar.getId(), avatar.getUUID(), avatar.getYRot(), avatar.getXRot(), avatar.getYHeadRot(), avatar.yBodyRot);
    }

    static final void transcenOrientation(net.minecraft.world.entity.monster.Zombie avatar)
    {
        TRANSCEN_WIRE.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(entitySupplier(avatar)), transcenFacing(avatar));
    }

    static final void transcenOrientation(net.minecraft.world.entity.monster.Zombie avatar, ServerPlayer player)
    {
        TRANSCEN_WIRE.send(PacketDistributor.PLAYER.with(playerSupplier(player)), transcenFacing(avatar));
    }

    static final void transcenBoss(net.minecraft.world.entity.monster.Zombie avatar, net.minecraft.server.level.ServerBossEvent bar, ServerPlayer player, boolean active)
    {
        TRANSCEN_WIRE.send(PacketDistributor.PLAYER.with(playerSupplier(player)), new TranscenBossBinding(avatar.getUUID(), bar.getId(), net.minecraftforge.lessiertranscen.TranscenNative.read(avatar), active));
    }

    static final void transcenBossReset()
    {
        TRANSCEN_WIRE.send(PacketDistributor.ALL.noArg(), new TranscenBossReset());
    }

    static final void transcenClearRequest()
    {
        TRANSCEN_WIRE.sendToServer(new TranscenClear());
    }
}
