import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.jar.*;
import java.util.regex.*;
import javax.script.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
/** Run the packaged coremod script and compare its replacement to the installed TES injection. */
public final class TranscenRenderProbe {
    static byte[] read(JarFile jar,String name)throws Exception{return jar.getInputStream(jar.getJarEntry(name)).readAllBytes();}
    static String target(List<AnnotationNode> annotations){
        if(annotations==null)return null;
        for(var annotation:annotations){
            if(annotation.values==null)continue;
            for(Object value:annotation.values){
                if(value instanceof String text&&text.startsWith("Lnet/minecraft/client/renderer/entity/EntityRenderer;"))return text;
                if(value instanceof AnnotationNode nested){var found=target(List.of(nested));if(found!=null)return found;}
                if(value instanceof List<?> list)for(Object element:list)if(element instanceof AnnotationNode nested){var found=target(List.of(nested));if(found!=null)return found;}
            }
        }
        return null;
    }
    public static void main(String[] args)throws Exception{
        try(var own=new JarFile(args[0]);var tes=new JarFile(args[1])){
            var script=new String(read(own,"transcen_presence.js"),StandardCharsets.UTF_8);
            var encoded=Pattern.compile("decode\\('([A-Za-z0-9+/=]+)'\\)").matcher(script);
            if(!encoded.find()||!Arrays.equals(Base64.getDecoder().decode(encoded.group(1)),read(own,"com/example/lessiertranscen/client/TranscenSeverRender.class")))throw new AssertionError("Packaged replacement template must equal the reobfuscated renderer class");
            var engine=new ScriptEngineManager().getEngineByName("nashorn");
            engine.eval(script.replace("var ASMAPI=Java.type('net.minecraftforge.coremod.api.ASMAPI');","var ASMAPI={mapMethod:function(name){return name;}};"));
            engine.eval("var rules=initializeCoreMod();var rendererRule=Object.keys(rules).filter(function(key){return rules[key].target.class==='net.minecraft.client.renderer.entity.EntityRenderDispatcher';})[0];");
            var method=new MethodNode(Opcodes.ACC_PUBLIC,"m_114384_","(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",null,null);
            engine.put("method",method);engine.eval("rules[rendererRule].transformer(method);");
            String injection=null;
            var entries=tes.entries();while(entries.hasMoreElements()){
                var entry=entries.nextElement();if(!entry.getName().endsWith("/EntityRenderDispatcherMixin.class"))continue;
                var node=new ClassNode();new ClassReader(read(tes,entry.getName())).accept(node,0);
                for(var mixinMethod:node.methods){String found=target(mixinMethod.visibleAnnotations);if(found==null)found=target(mixinMethod.invisibleAnnotations);if(found!=null)injection=found;}
            }
            if(injection==null)throw new AssertionError("TES injection target not found");
            String refmap=new String(read(tes,"tslatentitystatus.refmap.json"),StandardCharsets.UTF_8);
            var mapped=Pattern.compile(Pattern.quote("\""+injection+"\"")+"\\s*:\\s*\"([^\"]+)\"").matcher(refmap);
            if(!mapped.find())throw new AssertionError("TES reference mapping not found: "+injection);
            String actual=mapped.group(1);int count=0;
            for(var instruction:method.instructions)if(instruction instanceof MethodInsnNode call&&actual.equals("L"+call.owner+";"+call.name+call.desc))count++;
            if(count!=2||method.tryCatchBlocks.isEmpty())throw new AssertionError("TES anchors="+count+", full replacement exception handling="+method.tryCatchBlocks.size());
            if(own.getJarEntry("assets/lessiertranscen/lang/zh_cn.json")!=null)throw new AssertionError("Chinese translation remains in jar");
            System.out.println("PASS: packaged complete-render replacement; 2 actual TES 1.6.1 injection anchors; remapped template verified; zh_cn absent.");
        }
    }
}
