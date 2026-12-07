package net.minecraft.lessiertranscen.nativecore;

import net.minecraft.lessiertranscen.entity.AvatarAbsoluteKillClass;
import java.lang.invoke.*;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.*;

/** Constant call sites retain the original VM-resolved operation and its access/dispatch rules. */
public final class TranscenFlowBridge
{
    private static final Map<Class<?>,String> TRANSCEN_WRAPPERS=Map.of(
            Runnable.class,"transcenRunnable",Callable.class,"transcenCallable",Supplier.class,"transcenSupplier",
            Consumer.class,"transcenConsumer",Function.class,"transcenFunction",BiConsumer.class,"transcenBiConsumer",BiFunction.class,"transcenBiFunction");
    private static final MethodHandle TRANSCEN_LINK,TRANSCEN_DISCOVER;
    static
    {
        try
        {
            MethodHandles.Lookup lookup=MethodHandles.lookup();
            TRANSCEN_LINK=lookup.findStatic(AvatarAbsoluteKillClass.class,"transcenLink",MethodType.methodType(void.class,Object.class,Object.class));
            TRANSCEN_DISCOVER=lookup.findStatic(AvatarAbsoluteKillClass.class,"transcenDiscoverTask",MethodType.methodType(void.class,Object.class));
        }catch(ReflectiveOperationException failure)
        {throw new ExceptionInInitializerError(failure);}
    }
    private TranscenFlowBridge()
    {}
    public static final CallSite transcenBootstrap(MethodHandles.Lookup caller,String name,MethodType type,MethodHandle original,int flags,Class<?> staticOwner)throws ReflectiveOperationException
    {
        MethodHandle target=original.asType(type);
        if((flags&4)!=0)
        {
            // Outer filters run first: preserve left-to-right discover/wrap order from the old patch.
            for(int index=type.parameterCount()-1;index>=((flags&8)!=0?1:0);index--)
            {
                Class<?> argument=type.parameterType(index);String wrapper=TRANSCEN_WRAPPERS.get(argument);
                if(wrapper==null)continue;
                MethodHandle filter=MethodHandles.lookup().findStatic(AvatarAbsoluteKillClass.class,wrapper,MethodType.methodType(argument,argument));
                filter=MethodHandles.foldArguments(filter,TRANSCEN_DISCOVER.asType(MethodType.methodType(void.class,argument)));
                target=MethodHandles.filterArguments(target,index,filter);
            }
        }
        if((flags&3)!=0)
        {
            MethodHandle link;
            if((flags&2)!=0)
            {
                link=MethodHandles.insertArguments(TRANSCEN_LINK,0,staticOwner).asType(type.changeReturnType(void.class));
            }else
            {
                int last=type.parameterCount()-1;
                link=TRANSCEN_LINK.asType(MethodType.methodType(void.class,type.parameterType(0),type.parameterType(last)));
                link=MethodHandles.permuteArguments(link,type.changeReturnType(void.class),0,last);
            }
            // Observe before task wrapping and before the original put/add/store (including failures).
            target=MethodHandles.foldArguments(target,link);
        }
        return new ConstantCallSite(target);
    }
    public static final void transcenArrayStore(Object[] array,int index,Object value)
    {array[index]=value;}
}
