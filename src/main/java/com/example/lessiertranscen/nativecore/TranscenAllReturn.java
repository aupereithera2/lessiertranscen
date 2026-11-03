package com.example.lessiertranscen.nativecore;

import com.example.lessiertranscen.TranscenMod;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraftforge.fml.ModList;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Reversible primitive/void early returns, installed only by our existing CFLH. */
public final class TranscenAllReturn {
    public static volatile boolean transcenActive;
    private static volatile boolean transcenServer,transcenClient;
    private static volatile List<Path> transcenRoots=List.of();
    private static final Map<String,Boolean> TRANSCEN_FOREIGN=new ConcurrentHashMap<>();
    private static final String TRANSCEN_OWNER="com/example/lessiertranscen/nativecore/TranscenAllReturn";
    private TranscenAllReturn(){}
    public static void transcenSet(boolean client,boolean value){if(client)transcenClient=value;else transcenServer=value;transcenActive=transcenServer||transcenClient;}
    public static void transcenPrepare(){
        var roots=new ArrayList<Path>();
        for(var file:ModList.get().getModFiles()){
            if(file.getMods().stream().anyMatch(mod->mod.getModId().equals(TranscenMod.MODID)||mod.getModId().equals("minecraft")||mod.getModId().equals("forge")))continue;
            roots.add(file.getFile().findResource(""));
        }
        transcenRoots=List.copyOf(roots);
    }
    public static boolean transcenForeign(String name){
        if(name.startsWith("com/example/lessiertranscen/")||name.startsWith("net/minecraft/")||name.startsWith("net/minecraftforge/"))return false;
        return TRANSCEN_FOREIGN.computeIfAbsent(name,key->transcenRoots.stream().anyMatch(root->Files.isRegularFile(root.resolve(key+".class"))));
    }
    public static boolean transcenGuard(ClassNode node){
        if(!transcenForeign(node.name)||transcenPicture(node.superName)||node.interfaces.stream().anyMatch(TranscenAllReturn::transcenPicture))return false;
        // Rendering types are recognized through vanilla contracts, not foreign class/member names.
        for(var method:node.methods)if(method.desc.contains("Lnet/minecraft/client/")||method.desc.contains("Lcom/mojang/blaze3d/"))return false;
        boolean changed=false;
        boolean channel=node.fields.stream().anyMatch(field->field.desc.startsWith("Lnet/minecraftforge/network/"));
        for(var method:node.methods){
            if(method.name.startsWith("<")||(method.access&(Opcodes.ACC_ABSTRACT|Opcodes.ACC_NATIVE))!=0||method.instructions.size()==0)continue;
            if(Set.of("equals","hashCode","toString","clone","finalize").contains(method.name))continue;
            int sort=Type.getReturnType(method.desc).getSort();if(sort>=Type.ARRAY)continue;
            if(channel&&method.desc.equals("(Ljava/lang/String;)Z"))continue;
            boolean already=false;for(var insn:method.instructions)if(insn instanceof FieldInsnNode field&&field.owner.equals(TRANSCEN_OWNER))already=true;
            if(already)continue;
            var patch=new InsnList();var resume=new LabelNode();
            patch.add(new FieldInsnNode(Opcodes.GETSTATIC,TRANSCEN_OWNER,"transcenActive","Z"));patch.add(new JumpInsnNode(Opcodes.IFEQ,resume));
            switch(sort){
                case Type.VOID->patch.add(new InsnNode(Opcodes.RETURN));
                case Type.LONG->{patch.add(new InsnNode(Opcodes.LCONST_0));patch.add(new InsnNode(Opcodes.LRETURN));}
                case Type.FLOAT->{patch.add(new InsnNode(Opcodes.FCONST_0));patch.add(new InsnNode(Opcodes.FRETURN));}
                case Type.DOUBLE->{patch.add(new InsnNode(Opcodes.DCONST_0));patch.add(new InsnNode(Opcodes.DRETURN));}
                default->{patch.add(new InsnNode(Opcodes.ICONST_0));patch.add(new InsnNode(Opcodes.IRETURN));}
            }
            patch.add(resume);if((node.version&65535)>=50)patch.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));
            method.instructions.insert(patch);changed=true;
        }
        return changed;
    }
    private static boolean transcenPicture(String name){return name!=null&&(name.startsWith("net/minecraft/client/")||name.startsWith("com/mojang/blaze3d/"));}
}
