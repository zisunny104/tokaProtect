package dev.toka.protect.form;

import cn.nukkit.Player;
import cn.nukkit.event.player.PlayerFormRespondedEvent;
import cn.nukkit.form.window.FormWindow;
import dev.toka.protect.Main;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import static org.mockito.Mockito.*;

public class ProtectWindowTest {
    @Test public void revokedPermissionStopsAnOpenManagementWindow() {
        Main plugin = mock(Main.class, invocation -> invocation.getMethod().getName().equals("text")
                ? invocation.getArgument(1) : RETURNS_DEFAULTS.answer(invocation));
        Player player = mock(Player.class);
        when(plugin.isAdmin(player)).thenReturn(true);
        var windows = new ProtectWindow(plugin);
        windows.open(player);
        var form = ArgumentCaptor.forClass(FormWindow.class);
        verify(player).showFormWindow(form.capture());
        when(plugin.isAdmin(player)).thenReturn(false);
        form.getValue().setResponse("0");
        windows.onResponse(new PlayerFormRespondedEvent(player, 1, form.getValue()));
        verify(plugin, never()).getServer();
        verify(plugin, never()).command();
    }

    @Test public void replacingAWindowDropsItsOldCallback() {
        Main plugin = mock(Main.class, invocation -> invocation.getMethod().getName().equals("text")
                ? invocation.getArgument(1) : RETURNS_DEFAULTS.answer(invocation));
        Player player = mock(Player.class);
        when(plugin.isAdmin(player)).thenReturn(true);
        var windows = new ProtectWindow(plugin);
        windows.open(player);
        windows.open(player);
        var forms = ArgumentCaptor.forClass(FormWindow.class);
        verify(player, times(2)).showFormWindow(forms.capture());
        var old = forms.getAllValues().getFirst();
        old.setResponse("0");
        windows.onResponse(new PlayerFormRespondedEvent(player, 1, old));
        verify(plugin, never()).getServer();
    }
}
