package neo.menu.util;


import java.text.NumberFormat;
import java.util.Arrays;

import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

public class TranslationUtil {
    public static Component translateNumeric(String key, int[]... args) {
        Object[] realArgs = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            NumberFormat nf = NumberFormat.getInstance();
            if (args[i].length == 1) {
                realArgs[i] = nf.format(args[i][0]);
            } else {
                assert args[i].length == 2;
                realArgs[i] = nf.format(args[i][0]) + "/" + nf.format(args[i][1]);
            }
        }

        int[] override = new int[args.length];
        Arrays.fill(override, -1);
        for (int i = 0; i < args.length; i++) {
            int[] arg = args[i];
            if (arg == null) {
                throw new NullPointerException("args[" + i + "]");
            }
            if (arg.length == 1) {
                override[i] = arg[0];
            }
        }

        String lastKey = key;
        for (int flags = (1 << args.length) - 1; flags >= 0; flags--) {
            StringBuilder fullKey = new StringBuilder(key);
            for (int i = 0; i < args.length; i++) {
                fullKey.append('.');
                if (((flags & (1 << i)) != 0) && override[i] != -1) {
                    fullKey.append(override[i]);
                } else {
                    fullKey.append('n');
                }
            }
            lastKey = fullKey.toString();
            if (Language.getInstance().has(lastKey)) {
                return Component.translatable(lastKey, realArgs);
            }
        }
        return Component.translatable(lastKey, realArgs);
    }

    public static String translationKeyOf(String type, String id) {
        return type + "." + ModManagerInfo.MOD_ID + "." + id;
    }

    /** 設定の項目の説明 (翻訳に「<キー>.tooltip」があればカーソルを乗せた時に出す。無ければ出さない)。 */
    public static <T> net.minecraft.client.OptionInstance.TooltipSupplier<T> optionTooltip(String translationKey) {
        String key = translationKey + ".tooltip";
        return net.minecraft.locale.Language.getInstance().has(key)
                ? net.minecraft.client.OptionInstance.cachedConstantTooltip(net.minecraft.network.chat.Component.translatable(key))
                : net.minecraft.client.OptionInstance.noTooltip();
    }
}
