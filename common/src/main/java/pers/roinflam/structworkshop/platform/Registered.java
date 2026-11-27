package pers.roinflam.structworkshop.platform;

import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;

/** 登记后的注册项。Forge 系在注册事件之前 get() 会抛异常，用之前先 isPresent()。 */
public interface Registered<T> extends Supplier<T> {
    ResourceLocation id();

    boolean isPresent();
}
