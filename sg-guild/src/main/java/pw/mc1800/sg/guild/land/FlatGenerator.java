package pw.mc1800.sg.guild.land;

import org.bukkit.block.Biome;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;

import java.util.List;
import java.util.Random;

/** 平地公会世界生成器：Multiverse 建世界时用 -g SG-Guild。 */
public final class FlatGenerator extends ChunkGenerator {

    private final FlatPattern pattern;

    public FlatGenerator(FlatPattern pattern) {
        this.pattern = pattern;
    }

    @Override
    public void generateNoise(WorldInfo info, Random random, int chunkX, int chunkZ, ChunkData data) {
        int minY = Math.max(info.getMinHeight(), pattern.minY());
        for (int x = 0; x < 16; x++) {
            int wx = (chunkX << 4) + x;
            for (int z = 0; z < 16; z++) {
                int wz = (chunkZ << 4) + z;
                for (int y = minY; y <= pattern.topSolid(); y++) {
                    var m = pattern.at(wx, y, wz);
                    if (!m.isAir()) {
                        data.setBlock(x, y, z, m);
                    }
                }
            }
        }
    }

    @Override
    public BiomeProvider getDefaultBiomeProvider(WorldInfo worldInfo) {
        return new BiomeProvider() {
            @Override
            public Biome getBiome(WorldInfo info, int x, int y, int z) {
                return Biome.PLAINS;
            }

            @Override
            public List<Biome> getBiomes(WorldInfo info) {
                return List.of(Biome.PLAINS);
            }
        };
    }

    @Override
    public boolean shouldGenerateNoise() {
        return false;
    }

    @Override
    public boolean shouldGenerateSurface() {
        return false;
    }

    @Override
    public boolean shouldGenerateCaves() {
        return false;
    }

    @Override
    public boolean shouldGenerateDecorations() {
        return false;
    }

    @Override
    public boolean shouldGenerateMobs() {
        return false;
    }

    @Override
    public boolean shouldGenerateStructures() {
        return false;
    }

    @Override
    public org.bukkit.Location getFixedSpawnLocation(org.bukkit.World world, Random random) {
        // 出生在 (0,0) 格子东南角的十字路口
        int c = pattern.grid().offset() + pattern.grid().spacing() / 2;
        return new org.bukkit.Location(world, c + 0.5, pattern.groundY() + 1, c + 0.5);
    }
}
