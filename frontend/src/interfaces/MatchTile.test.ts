import { describe, expect, it } from 'vitest';
import MatchTile, { emptyTile, isFull, killEagle } from './MatchTile';
import { TileType } from './Tile';

describe('MatchTile helpers', () => {
    describe('isFull', () => {
        const tile = { ...emptyTile, capacity: 2, salmonsNumber: 2 };

        it('returns false when capacity is zero', () => {
            expect(isFull({ ...tile, capacity: 0, salmonsNumber: 0 })).toBe(false);
            expect(isFull({ ...tile, capacity: 0, salmonsNumber: 2 })).toBe(false);
        });

        it('returns true when the salmon count reaches or exceeds capacity', () => {
            expect(isFull(tile)).toBe(true);
            expect(isFull({ ...tile, salmonsNumber: 3 })).toBe(true);
        });

        it('also considers a rock tile full when capacity is reached', () => {
            expect(isFull({
                ...tile,
                tile: { ...tile.tile, type: TileType.ROCK },
            })).toBe(true);
        });

        it('returns false when salmon count is below capacity', () => {
            expect(isFull({ ...tile, salmonsNumber: 1 })).toBe(false);
        });
    });

    describe('killEagle', () => {
        it('turns an eagle tile into water and updates its image', () => {
            const tile: MatchTile = {
                ...emptyTile,
                tile: { id: 1, type: TileType.EAGLE, image: 'eagle-tile.png' },
            };

            killEagle(tile);

            expect(tile.tile.type).toBe(TileType.WATER);
            expect(tile.tile.image).toBe('water-tile.png');
        });

        it('leaves non-eagle tiles unchanged', () => {
            const tile = { ...emptyTile };

            killEagle(tile);

            expect(tile).toEqual(emptyTile);
        });

        it('changes the type even when the eagle has no image', () => {
            const tile: MatchTile = {
                ...emptyTile,
                tile: { id: 1, type: TileType.EAGLE, image: '' },
            };

            killEagle(tile);

            expect(tile.tile.type).toBe(TileType.WATER);
            expect(tile.tile.image).toBe('');
        });
    });
});
