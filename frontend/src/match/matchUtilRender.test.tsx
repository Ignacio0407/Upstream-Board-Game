import { render, screen } from '@testing-library/react';
import { describe, it, expect, vi } from 'vitest';
import * as matchUtilRender from './matchUtilRender';

vi.mock('../lobby/ColorParser', () => ({
    ColorToRgb: vi.fn((color: string) => `rgb-${color}`),
}));

describe('matchUtilRender', () => {
    const players = [
        { id: 1, name: 'Alice', color: 'RED', points: 10, alive: true, energy: 2 },
        { id: 2, name: 'Bob', color: 'BLUE', points: 5, alive: false, energy: 0 },
    ];

    describe('generatePlayerList', () => {
        it('renders each player and their points', () => {
            const list = matchUtilRender.generatePlayerList(players as any, 1);
            render(<table><tbody>{list}</tbody></table>);
            expect(screen.getByText('Alice')).toBeInTheDocument();
            expect(screen.getByText('Bob')).toBeInTheDocument();
            expect(screen.getByText('10')).toBeInTheDocument();
        });

        it("marks the active player's row with the table-row-active class", () => {
            const list = matchUtilRender.generatePlayerList(players as any, 1);
            const { container } = render(<table><tbody>{list}</tbody></table>);
            const rows = container.querySelectorAll('tr');
            expect(rows[0].className).toContain('table-row-active');
            expect(rows[1].className).not.toContain('table-row-active');
        });

        it("shows the alive/dead icon and the appropriate energy indicators", () => {
            const list = matchUtilRender.generatePlayerList(players as any, 1);
            const { container } = render(<table><tbody>{list}</tbody></table>);
            expect(container.querySelector('.fa-check-circle')).toBeInTheDocument();
            expect(container.querySelector('.fa-times-circle')).toBeInTheDocument();
            expect(container.querySelectorAll('.fa-bolt')).toHaveLength(2);
            expect(container.querySelector('.fa-tired')).toBeInTheDocument();
        });
    });

    describe('renderPlayerList', () => {
        it('wraps the player rows in a table with headers', () => {
            const list = matchUtilRender.generatePlayerList(players as any, 1);
            render(matchUtilRender.renderPlayerList(list));
            expect(screen.getByRole('table')).toBeInTheDocument();
            expect(screen.getByText('Name')).toBeInTheDocument();
            expect(screen.getByText('Energy')).toBeInTheDocument();
        });
    });

    describe('calculateSalmonPosition', () => {
        it.each([1, 2, 3, 4, 5])('returns defined left/top for %i salmons in the same cell', (num) => {
            const pos = matchUtilRender.calculateSalmonPosition(0, num);
            expect(pos.left).toBeDefined();
            expect(pos.top).toBeDefined();
        });

        it('places two salmons on opposite sides at the same height', () => {
            const pos0 = matchUtilRender.calculateSalmonPosition(0, 2);
            const pos1 = matchUtilRender.calculateSalmonPosition(1, 2);
            expect(pos0.left).not.toBe(pos1.left);
            expect(pos0.top).toBe(pos1.top);
        });

        it('returns the default centered position for an unaccounted amount', () => {
            const pos = matchUtilRender.calculateSalmonPosition(0, 6);
            expect(pos).toEqual(matchUtilRender.calculateSalmonPosition(0, 1));
        });
    });
});
