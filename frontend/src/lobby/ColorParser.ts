const COLOR_MAP: Record<string, string> = { // Cannot use Map because it is a more complex class
  '#FFFF00': 'YELLOW',
  '#FF0000': 'RED', 
  '#008F39': 'GREEN',
  '#572364': 'PURPLE',
  '#FFFFFF': 'WHITE'
};

function ColorToRgb(color: string | undefined): string {
    return Object.entries(COLOR_MAP).find(([, colorName]) => colorName === color)?.[0] ?? '';
}

function RgbToColor(rgbColor: string): string {
    return COLOR_MAP[rgbColor.toUpperCase()];
}

export { ColorToRgb, RgbToColor }