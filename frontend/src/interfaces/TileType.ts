export enum TileType {
    WATER = "WATER",
    ROCK = "ROCK",
    HERON = "HERON",
    BEAR = "BEAR",
    EAGLE = "EAGLE",
    JUMP = "JUMP",
    SEA = "SEA",
    SPAWNING = "SPAWNING",
    EMPTY = "EMPTY"
}

const tileImages: Record<TileType, string> = {
    [TileType.WATER]: "/images/tiles/water.webp",
    [TileType.ROCK]: "/images/tiles/rock.webp",
    [TileType.HERON]: "/images/tiles/heron.webp",
    [TileType.BEAR]: "/images/tiles/bear.webp",
    [TileType.EAGLE]: "/images/tiles/eagle.webp",
    [TileType.JUMP]: "/images/tiles/jump.webp",
    [TileType.SEA]: "/images/tiles/sea.webp",
    [TileType.SPAWNING]: "/images/tiles/spawning.webp",
    [TileType.EMPTY]: "/images/tiles/empty.webp"
};

export const getTileImage = (tileType: TileType) => tileImages[tileType];
