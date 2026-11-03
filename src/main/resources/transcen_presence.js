var ASMAPI=Java.type('net.minecraftforge.coremod.api.ASMAPI');
var Opcodes=Java.type('org.objectweb.asm.Opcodes');
var InsnList=Java.type('org.objectweb.asm.tree.InsnList');
var InsnNode=Java.type('org.objectweb.asm.tree.InsnNode');
var VarInsnNode=Java.type('org.objectweb.asm.tree.VarInsnNode');
var MethodInsnNode=Java.type('org.objectweb.asm.tree.MethodInsnNode');
var TypeInsnNode=Java.type('org.objectweb.asm.tree.TypeInsnNode');
var JumpInsnNode=Java.type('org.objectweb.asm.tree.JumpInsnNode');
var LabelNode=Java.type('org.objectweb.asm.tree.LabelNode');
var ward='com/example/lessiertranscen/entity/TranscenWard';
var bridge='com/example/lessiertranscen/entity/TranscenSight';
var access='Lnet/minecraft/world/level/entity/EntityAccess;';
var getter='Lnet/minecraft/world/level/entity/LevelEntityGetter;';
var test='Lnet/minecraft/world/level/entity/EntityTypeTest;';
var abort='Lnet/minecraft/util/AbortableIterationConsumer;';
var box='Lnet/minecraft/world/phys/AABB;';
function call(list,name,desc){list.add(new MethodInsnNode(Opcodes.INVOKESTATIC,bridge,name,desc,false));}
function variable(list,index){list.add(new VarInsnNode(Opcodes.ALOAD,index));}
function patch(node,kind){
    if(kind==='transcenRender'){
        var template=new (Java.type('org.objectweb.asm.tree.ClassNode'))();
        new (Java.type('org.objectweb.asm.ClassReader'))(Java.type('java.util.Base64').getDecoder().decode('__TRANSCEN_RENDER_BODY__')).accept(template,0);
        for(var mi=0;mi<template.methods.size();mi++){
            var source=template.methods.get(mi);if(source.name!=='transcenRender')continue;
            // Static local 0 is the dispatcher, exactly matching the instance method's this.
            node.instructions=source.instructions;node.tryCatchBlocks=source.tryCatchBlocks;
            node.localVariables=source.localVariables;node.maxLocals=source.maxLocals;node.maxStack=source.maxStack;
            return node;
        }
        throw new Error('TES-compatible replacement renderer missing');
    }
    if(kind.indexOf('ward')===0)return transcenWardPatch(node,kind);
    if(kind==='typed'||kind==='typedBounds'||kind==='bounds'||kind==='count'){
        node.instructions.clear();node.tryCatchBlocks.clear();if(node.localVariables!==null)node.localVariables.clear();
        var list=node.instructions;variable(list,0);
        if(kind==='count'){call(list,'transcenCount','(Ljava/lang/Object;)I');list.add(new InsnNode(Opcodes.IRETURN));}
        else if(kind==='bounds'){variable(list,1);variable(list,2);call(list,'transcenBounded','(Ljava/lang/Object;'+box+'Ljava/util/function/Consumer;)V');list.add(new InsnNode(Opcodes.RETURN));}
        else {variable(list,1);if(kind==='typedBounds')variable(list,2);else list.add(new InsnNode(Opcodes.ACONST_NULL));variable(list,kind==='typedBounds'?3:2);call(list,'transcenTyped','(Ljava/lang/Object;'+test+box+abort+')V');list.add(new InsnNode(Opcodes.RETURN));}
    }else{
        var instructions=node.instructions.toArray();
        for(var i=0;i<instructions.length;i++)if(instructions[i].getOpcode()===Opcodes.ARETURN){
            var tail=new InsnList();variable(tail,0);
            if(kind==='view')call(tail,'transcenView','('+getter+'Ljava/lang/Object;)'+getter);
            if(kind==='all')call(tail,'transcenIterable','(Ljava/lang/Iterable;Ljava/lang/Object;)Ljava/lang/Iterable;');
            if(kind==='id'){tail.add(new VarInsnNode(Opcodes.ILOAD,1));call(tail,'transcenId','('+access+'Ljava/lang/Object;I)'+access);}
            if(kind==='uuid'){variable(tail,1);call(tail,'transcenUuid','('+access+'Ljava/lang/Object;Ljava/util/UUID;)'+access);}
            node.instructions.insertBefore(instructions[i],tail);
        }
    }
    return node;
}

function transcenWardPatch(node,kind){
    if(kind==='wardData'){
        var instructions=node.instructions.toArray();
        for(var i=0;i<instructions.length;i++)if(instructions[i].getOpcode()===Opcodes.ARETURN){var code=new InsnList();variable(code,0);variable(code,1);code.add(new MethodInsnNode(Opcodes.INVOKESTATIC,ward,'transcenData','(Ljava/lang/Object;Lnet/minecraft/network/syncher/SynchedEntityData;Lnet/minecraft/network/syncher/EntityDataAccessor;)Ljava/lang/Object;',false));node.instructions.insertBefore(instructions[i],code);}return node;
    }
    if(kind==='wardTick'){
        node.instructions.clear();node.tryCatchBlocks.clear();if(node.localVariables!==null)node.localVariables.clear();
        variable(node.instructions,0);variable(node.instructions,1);node.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC,'com/example/lessiertranscen/entity/TranscenAnchor','transcenTickAll','(Lnet/minecraft/world/level/entity/EntityTickList;Ljava/util/function/Consumer;)V',false));node.instructions.add(new InsnNode(Opcodes.RETURN));return node;
    }
    var code=new InsnList();var resume=new LabelNode();
    variable(code,kind==='wardDelete'||kind==='wardContains'?1:0);
    code.add(new MethodInsnNode(Opcodes.INVOKESTATIC,ward,kind==='wardHealth'||kind==='wardHurt'?'transcenHurtBlocked':'transcenProtected','(Ljava/lang/Object;)Z',false));
    code.add(new JumpInsnNode(Opcodes.IFEQ,resume));
    if(kind==='wardHealth'){variable(code,0);code.add(new MethodInsnNode(Opcodes.INVOKESTATIC,ward,'transcenHealth','(Ljava/lang/Object;)F',false));code.add(new InsnNode(Opcodes.FRETURN));}
    else if(kind==='wardMax'){variable(code,0);code.add(new MethodInsnNode(Opcodes.INVOKESTATIC,ward,'transcenMaximum','(Ljava/lang/Object;)F',false));code.add(new InsnNode(Opcodes.FRETURN));}
    else if(kind==='wardReason'){code.add(new InsnNode(Opcodes.ACONST_NULL));code.add(new InsnNode(Opcodes.ARETURN));}
    else if(kind==='wardDelete'||kind==='wardDeath')code.add(new InsnNode(Opcodes.RETURN));
    else {code.add(new InsnNode(kind==='wardAlive'||kind==='wardContains'?Opcodes.ICONST_1:Opcodes.ICONST_0));code.add(new InsnNode(Opcodes.IRETURN));}
    code.add(resume);node.instructions.insert(code);return node;
}

function initializeCoreMod(){
    var output={};var index=0;
    function add(cls,name,desc,kind){var key='transcen_'+(index++);output[key]={target:{type:'METHOD',class:cls,methodName:ASMAPI.mapMethod(name),methodDesc:desc},transformer:function(node){return patch(node,kind);}};}
    add('net.minecraft.server.level.ServerLevel','m_142646_','()'+getter,'view');
    add('net.minecraft.client.multiplayer.ClientLevel','m_142646_','()'+getter,'view');
    var lookup='net.minecraft.world.level.entity.EntityLookup';
    add(lookup,'m_156812_','(I)'+access,'id');add(lookup,'m_156819_','(Ljava/util/UUID;)'+access,'uuid');
    add(lookup,'m_156811_','()Ljava/lang/Iterable;','all');
    var adapter='net.minecraft.world.level.entity.LevelEntityGetterAdapter';
    add(adapter,'m_142597_','(I)'+access,'id');add(adapter,'m_142694_','(Ljava/util/UUID;)'+access,'uuid');
    add(adapter,'m_142273_','()Ljava/lang/Iterable;','all');
    add('net.minecraft.world.level.entity.PersistentEntitySectionManager','m_157567_','()'+getter,'view');
    add('net.minecraft.world.level.entity.TransientEntitySectionManager','m_157645_','()'+getter,'view');
    var entity='net.minecraft.world.entity.Entity',living='net.minecraft.world.entity.LivingEntity';
    add(entity,'m_146911_','()Lnet/minecraft/world/entity/Entity$RemovalReason;','wardReason');
    add(entity,'m_213877_','()Z','wardFalse');
    add(entity,'m_6469_','(Lnet/minecraft/world/damagesource/DamageSource;F)Z','wardHurt');
    add(living,'m_6469_','(Lnet/minecraft/world/damagesource/DamageSource;F)Z','wardHurt');
    add(living,'m_21223_','()F','wardHealth');add(living,'m_21233_','()F','wardMax');
    add(living,'m_6084_','()Z','wardAlive');add(living,'m_21224_','()Z','wardFalse');
    add(living,'m_6667_','(Lnet/minecraft/world/damagesource/DamageSource;)V','wardDeath');
    add('net.minecraft.network.syncher.SynchedEntityData','m_135370_','(Lnet/minecraft/network/syncher/EntityDataAccessor;)Ljava/lang/Object;','wardData');
    add(lookup,'m_156822_','('+access+')V','wardDelete');
    var ticks='net.minecraft.world.level.entity.EntityTickList';
    add(ticks,'m_156912_','(Lnet/minecraft/world/entity/Entity;)V','wardDelete');
    add(ticks,'m_156914_','(Lnet/minecraft/world/entity/Entity;)Z','wardContains');
    add(ticks,'m_156910_','(Ljava/util/function/Consumer;)V','wardTick');
    add('net.minecraft.server.level.ChunkMap','m_140331_','(Lnet/minecraft/world/entity/Entity;)V','wardDelete');
    add('net.minecraft.world.level.entity.PersistentEntitySectionManager','m_157585_','('+access+')V','wardDelete');
    add('net.minecraft.client.renderer.entity.EntityRenderDispatcher','m_114384_','(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V','transcenRender');
    return output;
}
