package fun.justs.util;

import com.ssblur.scriptor.data.components.DictionaryData;
import com.ssblur.scriptor.data.components.ScriptorDataComponents;
import com.ssblur.scriptor.data.saved_data.PlayerScriptionarySavedData;
import com.ssblur.scriptor.item.ScriptorItems;
import kotlin.Pair;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.WritableBookContent;
import net.minecraft.world.item.component.WrittenBookContent;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

public final class KnownWords {
    public enum Source {
        SCRIPTIONARY,
        OBSERVATIONS,
        SPELLBOOKS
    }

    private KnownWords() {}

    public static Set<String> collect(ServerPlayer player, Collection<String> vocabulary, Set<Source> sources) {
        Set<String> out = new HashSet<>();
        Inventory inv = player.getInventory();

        if (sources.contains(Source.SCRIPTIONARY) || sources.contains(Source.SPELLBOOKS)) {
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack stack = inv.getItem(i);
                if (stack.isEmpty()) continue;
                if (sources.contains(Source.SCRIPTIONARY) && stack.is(ScriptorItems.INSTANCE.getDICTIONARY().get())) {
                    DictionaryData data = stack.get(ScriptorDataComponents.INSTANCE.getDICTIONARY_DATA());
                    if (data != null) for (var entry : data.values()) if (!entry.isEmpty()) addTokens(out, entry.get(0));
                }
                if (sources.contains(Source.SPELLBOOKS)
                        && BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals("scriptor")) {
                    WrittenBookContent written = stack.get(DataComponents.WRITTEN_BOOK_CONTENT);
                    if (written != null) for (var page : written.pages()) addTokens(out, page.raw().getString());
                    WritableBookContent writable = stack.get(DataComponents.WRITABLE_BOOK_CONTENT);
                    if (writable != null) for (Filterable<String> page : writable.pages()) addTokens(out, page.raw());
                }
            }
        }

        if (sources.contains(Source.OBSERVATIONS)) {
            PlayerScriptionarySavedData data = PlayerScriptionarySavedData.Companion.computeIfAbsent(player);
            if (data != null) for (Pair<String, String> obs : data.getObservations()) addTokens(out, obs.getFirst());
        }

        out.retainAll(new HashSet<>(vocabulary));
        return out;
    }

    private static void addTokens(Set<String> out, String text) {
        for (String t : text.trim().split("\\s+")) if (!t.isEmpty()) out.add(t);
    }
}
