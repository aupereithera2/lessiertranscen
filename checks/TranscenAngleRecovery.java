import java.lang.instrument.*;
import java.nio.file.*;
import java.util.jar.*;
import com.sun.tools.attach.VirtualMachine;
/** One-off recovery of this mod's own class in the already frozen game, never installed as a mod. */
public final class TranscenAngleRecovery {
    public static void agentmain(String fixedJar,Instrumentation instrumentation)throws Exception{
        Class<?> target=null;
        for(var type:instrumentation.getAllLoadedClasses())if(type.getName().equals("com.example.lessiertranscen.nativecore.TranscenTopology")){target=type;break;}
        if(target==null)throw new IllegalStateException("Own mod topology class is not loaded");
        try(var jar=new JarFile(fixedJar)){
            byte[] bytes=jar.getInputStream(jar.getJarEntry("com/example/lessiertranscen/nativecore/TranscenTopology.class")).readAllBytes();
            instrumentation.redefineClasses(new ClassDefinition(target,bytes));
        }
        Files.writeString(Path.of(fixedJar+".live-status"),"APPLIED: only lessiertranscen TranscenTopology was redefined.");
    }
    public static void main(String[] args)throws Exception{
        var vm=VirtualMachine.attach(args[0]);
        try{vm.loadAgent(args[1],args[2]);}finally{vm.detach();}
        System.out.println("Own-mod angle-loop recovery applied.");
    }
}
