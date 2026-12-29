import { describe, expect, it } from 'vitest';
import MatchTile, { emptyTile, isFull, killEagle } from './MatchTile';
import { TileType } from './TileType';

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
                tileType: TileType.ROCK,
            })).toBe(true);
        });

        it('returns false when salmon count is below capacity', () => {
            expect(isFull({ ...tile, salmonsNumber: 1 })).toBe(false);
        });
    });

    describe('killEagle', () => {
        it('turns an eagle tile into water', () => {
            const tile: MatchTile = {
                ...emptyTile,
                tileType: TileType.EAGLE,
            };

            killEagle(tile);

            expect(tile.tileType).toBe(TileType.WATER);
        });

        it('leaves non-eagle tiles unchanged', () => {
            const tile = { ...emptyTile };

            killEagle(tile);

            expect(tile).toEqual(emptyTile);
        });

        it('changes the type to water', () => {
            const tile: MatchTile = {
                ...emptyTile,
                tileType: TileType.EAGLE,
            };

            killEagle(tile);

            expect(tile.tileType).toBe(TileType.WATER);
        });
    });
});
