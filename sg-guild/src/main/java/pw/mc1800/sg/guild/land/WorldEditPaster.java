package pw.mc1800.sg.guild.land;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormat;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormats;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardReader;
import com.sk89q.worldedit.function.operation.Operation;
import com.sk89q.worldedit.function.operation.Operations;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.session.ClipboardHolder;
import org.bukkit.World;

import java.io.File;
import java.io.FileInputStream;

/** 用 WorldEdit/FAWE 粘贴 schematic。只有装了 WorldEdit 时才会加载这个类。 */
final class WorldEditPaster {

    private WorldEditPaster() {
    }

    /** 以 schematic 复制时的原点对准 (x, y, z) 粘贴，空气不覆盖。 */
    static void paste(File file, World world, int x, int y, int z) throws Exception {
        ClipboardFormat format = ClipboardFormats.findByPath(file.toPath());
        if (format == null) {
            throw new IllegalArgumentException("不认识的 schematic 格式：" + file.getName());
        }
        Clipboard clipboard;
        try (ClipboardReader reader = format.getReader(new FileInputStream(file))) {
            clipboard = reader.read();
        }
        try (EditSession session = WorldEdit.getInstance().newEditSession(BukkitAdapter.adapt(world))) {
            Operation op = new ClipboardHolder(clipboard).createPaste(session)
                    .to(BlockVector3.at(x, y, z))
                    .ignoreAirBlocks(true)
                    .build();
            Operations.complete(op);
        }
    }
}
