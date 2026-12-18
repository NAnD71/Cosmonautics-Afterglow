package dev.afterglowbliss.mixin;
import dev.afterglowbliss.SeatView;
import net.minecraft.client.gui.Gui;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Don't repeat the normal dismount tutorial for an already seated pilot. */
@Mixin(value=Gui.class,remap=false)
abstract class MountHint {
    @Inject(method="setOverlayMessage",at=@At("HEAD"),cancellable=true)
    private void afterglow$hint(Component message,boolean colors,CallbackInfo ci){
        if(message!=null && message.getContents() instanceof TranslatableContents t &&
                t.getKey().equals("mount.onboard") && SeatView.restoringSameSeat())ci.cancel();
    }
}
