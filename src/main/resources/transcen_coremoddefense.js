var ASMAPI=Java.type('net.minecraftforge.coremod.api.ASMAPI');
var Opcodes=Java.type('org.objectweb.asm.Opcodes');
var InsnList=Java.type('org.objectweb.asm.tree.InsnList');
var InsnNode=Java.type('org.objectweb.asm.tree.InsnNode');
var VarInsnNode=Java.type('org.objectweb.asm.tree.VarInsnNode');
var MethodInsnNode=Java.type('org.objectweb.asm.tree.MethodInsnNode');
var TypeInsnNode=Java.type('org.objectweb.asm.tree.TypeInsnNode');
var JumpInsnNode=Java.type('org.objectweb.asm.tree.JumpInsnNode');
var LabelNode=Java.type('org.objectweb.asm.tree.LabelNode');
var ward='net/minecraft/lessiertranscen/entity/AvatarCoreModDefenseClass';
var bridge='net/minecraft/lessiertranscen/entity/AvatarEntityGetterClass';
var access='Lnet/minecraft/world/level/entity/EntityAccess;';
var getter='Lnet/minecraft/world/level/entity/LevelEntityGetter;';
var test='Lnet/minecraft/world/level/entity/EntityTypeTest;';
var abort='Lnet/minecraft/util/AbortableIterationConsumer;';
var box='Lnet/minecraft/world/phys/AABB;';
function call(list,name,desc){list.add(new MethodInsnNode(Opcodes.INVOKESTATIC,bridge,name,desc,false));}
function variable(list,index){list.add(new VarInsnNode(Opcodes.ALOAD,index));}
function patch(node,kind){
    if(kind.indexOf('ward')===0)return transcenWardPatch(node,kind);
    if(kind==='ensureTick'){
        var list=node.instructions.toArray();
        for(var j=0;j<list.length;j++)if(list[j].getOpcode()===Opcodes.RETURN){
            var ins=new InsnList();variable(ins,0);
            ins.add(new MethodInsnNode(Opcodes.INVOKESTATIC,'net/minecraft/lessiertranscen/entity/AvatarRessurectClass','transcenEnsureTicked','(Lnet/minecraft/world/level/Level;)V',false));
            node.instructions.insertBefore(list[j],ins);
        }
        return node;
    }
    var instructions=node.instructions.toArray();
    for(var i=0;i<instructions.length;i++)if(instructions[i].getOpcode()===Opcodes.ARETURN){
        var tail=new InsnList();variable(tail,0);
        if(kind==='view')call(tail,'transcenView','('+getter+'Ljava/lang/Object;)'+getter);
        if(kind==='all')call(tail,'transcenIterable','(Ljava/lang/Iterable;Ljava/lang/Object;)Ljava/lang/Iterable;');
        if(kind==='id'){tail.add(new VarInsnNode(Opcodes.ILOAD,1));call(tail,'transcenId','('+access+'Ljava/lang/Object;I)'+access);}
        if(kind==='uuid'){variable(tail,1);call(tail,'transcenUuid','('+access+'Ljava/lang/Object;Ljava/util/UUID;)'+access);}
        node.instructions.insertBefore(instructions[i],tail);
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
        variable(node.instructions,0);variable(node.instructions,1);node.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC,'net/minecraft/lessiertranscen/entity/AvatarRessurectClass','transcenTickAll','(Lnet/minecraft/world/level/entity/EntityTickList;Ljava/util/function/Consumer;)V',false));node.instructions.add(new InsnNode(Opcodes.RETURN));return node;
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

// Authorized, narrowly scoped compatibility for saki's ASM visitor mixin.
// An empty Object-based mixin does not require resolving the inaccessible ASM superclass.
function punishTargetingGarbageModVisitorMixin(punishTargetingGarbageModNode){
    var punishTargetingGarbageModHandler='sakiko$omniKeepPatch';
    var punishTargetingGarbageModRemoved=false;
    for(var punishTargetingGarbageModIndex=punishTargetingGarbageModNode.methods.size()-1;punishTargetingGarbageModIndex>=0;punishTargetingGarbageModIndex--){
        if(punishTargetingGarbageModNode.methods.get(punishTargetingGarbageModIndex).name===punishTargetingGarbageModHandler){
            punishTargetingGarbageModNode.methods['remove(int)'](punishTargetingGarbageModIndex);
            punishTargetingGarbageModRemoved=true;
        }
    }
    if(!punishTargetingGarbageModRemoved){
        if(punishTargetingGarbageModNode.superName==='java/lang/Object')return punishTargetingGarbageModNode;
        throw new Error('punishTargetingGarbageMod: expected saki visitor handler missing; refusing an unknown patch layout');
    }
    punishTargetingGarbageModNode.superName='java/lang/Object';
    for(var punishTargetingGarbageModConstructorIndex=0;punishTargetingGarbageModConstructorIndex<punishTargetingGarbageModNode.methods.size();punishTargetingGarbageModConstructorIndex++){
        var punishTargetingGarbageModConstructor=punishTargetingGarbageModNode.methods.get(punishTargetingGarbageModConstructorIndex);
        if(punishTargetingGarbageModConstructor.name!=='<init>')continue;
        punishTargetingGarbageModConstructor.instructions.clear();punishTargetingGarbageModConstructor.tryCatchBlocks.clear();
        if(punishTargetingGarbageModConstructor.localVariables!==null)punishTargetingGarbageModConstructor.localVariables.clear();
        punishTargetingGarbageModConstructor.instructions.add(new VarInsnNode(Opcodes.ALOAD,0));
        punishTargetingGarbageModConstructor.instructions.add(new MethodInsnNode(Opcodes.INVOKESPECIAL,'java/lang/Object','<init>','()V',false));
        punishTargetingGarbageModConstructor.instructions.add(new InsnNode(Opcodes.RETURN));
        punishTargetingGarbageModConstructor.maxStack=1;
    }
    Java.type('java.lang.System').out.println('[lessiertranscen] punishTargetingGarbageMod: neutralized only saki OmniPatchGuardMixin; ASM superclass dependency removed');
    return punishTargetingGarbageModNode;
}

function initializeCoreMod(){
    var output={};var index=0;
    output.punishTargetingGarbageModVisitorMixin={
        target:{type:'CLASS',name:'cn.blockforge.generated.boss6boss66615807.mixin.OmniPatchGuardMixin'},
        transformer:punishTargetingGarbageModVisitorMixin
    };
    function add(cls,name,desc,kind){var key='transcen_'+(index++);output[key]={target:{type:'METHOD',class:cls,methodName:ASMAPI.mapMethod(name),methodDesc:desc},transformer:function(node){return patch(node,kind);}};}
    add('net.minecraft.server.level.ServerLevel','m_142646_','()'+getter,'view');
    add('net.minecraft.server.level.ServerLevel','m_8793_','(Ljava/util/function/BooleanSupplier;)V','ensureTick');
    add('net.minecraft.client.multiplayer.ClientLevel','m_142646_','()'+getter,'view');
    add('net.minecraft.client.multiplayer.ClientLevel','m_104804_','()V','ensureTick');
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
    return output;
}
