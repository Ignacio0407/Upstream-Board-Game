import { describe, expect, it } from 'vitest';
import Salmon, { getExitCoord, getSalmonImage, replaceSalmon } from './Salmon';

describe('Salmon helpers', () => {
    describe('getSalmonImage', () => {
        it('uses the single-salmon sprite when one remains', () => {
            expect(getSalmonImage('RED', 1)).toBe('/images/salmons/Red_1.webp');
        });

        it('uses the pair sprite otherwise', () => {
            expect(getSalmonImage('YELLOW', 2)).toBe('/images/salmons/Yellow_2.webp');
        });
    });

    describe('replaceSalmon', () => {
        const salmons = [
            { id: 1, salmonsNumber: 2 },
            { id: 2, salmonsNumber: 1 },
        ] as Salmon[];

        it('replaces the salmon with the matching id', () => {
            const updated = { id: 1, salmonsNumber: 1 } as Salmon;

            expect(replaceSalmon(salmons, updated)).toEqual([updated, salmons[1]]);
        });

        it('removes salmon groups with no salmon remaining', () => {
            const updated = { id: 1, salmonsNumber: 0 } as Salmon;

            expect(replaceSalmon(salmons, updated)).toEqual([salmons[1]]);
        });

        it('keeps the original array unchanged', () => {
            const updated = { id: 1, salmonsNumber: 0 } as Salmon;

            replaceSalmon(salmons, updated);

            expect(salmons).toHaveLength(2);
            expect(salmons[0].salmonsNumber).toBe(2);
        });
    });

    describe('getExitCoord', () => {
        it('returns the salmon exit cell coordinates', () => {
            const salmon = { coordinate: { x: 2, y: 3 } } as Salmon;

            expect(getExitCoord(salmon)).toEqual({ x: 2, y: 3 });
        });

        it('normalizes coordinate values to numbers', () => {
            const salmon = { coordinate: { x: '1', y: '4' } } as unknown as Salmon;

            expect(getExitCoord(salmon)).toEqual({ x: 1, y: 4 });
        });

        it('defaults to the origin when the coordinate is null', () => {
            const salmon = { coordinate: null } as unknown as Salmon;

            expect(getExitCoord(salmon)).toEqual({ x: 0, y: 0 });
        });
    });
});
