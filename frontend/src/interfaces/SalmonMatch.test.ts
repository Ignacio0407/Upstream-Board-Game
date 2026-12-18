import { describe, expect, it } from 'vitest';
import SalmonMatch, { getExitCoord, getSalmonImage, replaceSalmon } from './SalmonMatch';

describe('SalmonMatch helpers', () => {
    describe('getSalmonImage', () => {
        it('uses the single-salmon image when one salmon remains', () => {
            expect(getSalmonImage('/images/salmon2.png', 1)).toBe('/images/salmon1.png');
        });

        it('keeps the existing image when more than one salmon remains', () => {
            expect(getSalmonImage('/images/salmon2.png', 2)).toBe('/images/salmon2.png');
        });

        it('keeps the image when it does not contain a two-salmon marker', () => {
            expect(getSalmonImage('/images/salmon.png', 1)).toBe('/images/salmon.png');
        });
    });

    describe('replaceSalmon', () => {
        const salmons = [
            { id: 1, salmonsNumber: 2 },
            { id: 2, salmonsNumber: 1 },
        ] as SalmonMatch[];

        it('replaces the salmon with the matching id', () => {
            const updated = { id: 1, salmonsNumber: 1 } as SalmonMatch;

            expect(replaceSalmon(salmons, updated)).toEqual([updated, salmons[1]]);
        });

        it('removes salmon groups with no salmon remaining', () => {
            const updated = { id: 1, salmonsNumber: 0 } as SalmonMatch;

            expect(replaceSalmon(salmons, updated)).toEqual([salmons[1]]);
        });

        it('keeps the original array unchanged', () => {
            const updated = { id: 1, salmonsNumber: 0 } as SalmonMatch;

            replaceSalmon(salmons, updated);

            expect(salmons).toHaveLength(2);
            expect(salmons[0].salmonsNumber).toBe(2);
        });
    });

    describe('getExitCoord', () => {
        it('returns the salmon exit cell coordinates', () => {
            const salmon = { coordinate: { x: 2, y: 3 } } as SalmonMatch;

            expect(getExitCoord(salmon)).toEqual({ x: 2, y: 3 });
        });

        it('normalizes coordinate values to numbers', () => {
            const salmon = { coordinate: { x: '1', y: '4' } } as unknown as SalmonMatch;

            expect(getExitCoord(salmon)).toEqual({ x: 1, y: 4 });
        });

        it('defaults to the origin when the coordinate is null', () => {
            const salmon = { coordinate: null } as unknown as SalmonMatch;

            expect(getExitCoord(salmon)).toEqual({ x: 0, y: 0 });
        });
    });
});
