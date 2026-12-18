import Player from "../interfaces/Player";
import { ColorToRgb } from "../lobby/ColorParser";

export const generatePlayerList = (players:Player[], actualPlayerId:number) => {
    return players.map((p) => (
        <tr key={p.id} className={`table-row ${p.id === actualPlayerId ? 'table-row-active' : ''}`}>
            <td className="table-cell player-cell-name">{p.name}</td>
            <td className="table-cell player-cell-color" style={{ textAlign: 'center', verticalAlign: 'middle' }}>
                <div className="player-color-circle" style={{ backgroundColor: `${ColorToRgb(p.color)}` }}></div>
            </td>   
            <td className="table-cell player-cell-points">{p.points}</td>
            <td className="table-cell player-cell-alive">
                {p.alive 
                    ? <i className="fa fa-check-circle" style={{ color: 'green' }}></i> 
                    : <i className="fa fa-times-circle" style={{ color: 'red' }}></i>}
            </td>
            <td className="table-cell player-cell-energy">
                {p.energy > 0 
                    ? Array.from({ length: p.energy }).map((_, i) => (
                        <i key={`energy-${p.id}-${i}`} className="fa fa-bolt" style={{ color: '#FFD700', marginRight: '4px' }}></i>
                    )) 
                    : <i className="fa fa-tired" style={{ color: '#FF8888' }}></i>}
            </td>
        </tr>
    ));
};

export const renderPlayerList = (playerList:JSX.Element[]) => {
    return <table className="users-table">
                <thead>
                    <tr>
                        <th className="table-header">Name</th>
                        <th className="table-header">Color</th>
                        <th className="table-header">Points</th>
                        <th className="table-header">Alive</th>
                        <th className="table-header">Energy</th>
                    </tr>
                </thead>
                <tbody>
                    {playerList}
                </tbody>
            </table>
}

export const calculateSalmonPosition = (index: number, totalSalmons: number) => {
  // We keep the original pixel values to act as our reference proportions
  const refTileWidth = 250;
  const refTileHeight = 217;
  const refSalmonWidth = 80;
  const refSalmonHeight = 77;

  // Center of the hexagon (adjusted to center the salmon)
  const centerX = refTileWidth / 2 - refSalmonWidth / 2;
  const centerY = refTileHeight / 2 - refSalmonHeight / 2;

  // Radius from hexagon center to salmons
  const radius = 60;

  let x: number, y: number;

  if (totalSalmons === 1) {
    x = centerX;
    y = centerY;
  } else {
    let angle = 0;

    switch (totalSalmons) {
      case 2: {
        // 2 salmons: one smoothly to the left, the other to the right, in the vertical center
        const offset = 40; // horizontal separation
        x = refTileWidth / 2 + (index === 0 ? -offset : +offset) - refSalmonWidth / 2;
        y = refTileHeight / 2 - refSalmonHeight / 2;
        break;
      }

      case 3: {
        // Triangle: angles 0°, 120°, 240° (starting from the top)
        angle = (index * 2 * Math.PI) / 3 - Math.PI / 2; // -PI/2 to start from the top
        x = refTileWidth / 2 + radius * Math.cos(angle) - refSalmonWidth / 2;
        y = refTileHeight / 2 + radius * Math.sin(angle) - refSalmonHeight / 2;
        break;
      }

      case 4: {
        // Square: angles 45°, 135°, 225°, 315° (rotated so it's not in a cross)
        angle = (index * 2 * Math.PI) / 4 + Math.PI / 4; // +PI/4 to start from a corner
        x = refTileWidth / 2 + radius * Math.cos(angle) - refSalmonWidth / 2;
        y = refTileHeight / 2 + radius * Math.sin(angle) - refSalmonHeight / 2;
        break;
      }

      case 5: {
        // Pentagon: 5 points, each 72°, starting from the top
        angle = (index * 2 * Math.PI) / 5 - Math.PI / 2; // start from the top
        x = refTileWidth / 2 + radius * Math.cos(angle) - refSalmonWidth / 2;
        y = refTileHeight / 2 + radius * Math.sin(angle) - refSalmonHeight / 2;
        break;
      }
      default: {
        x = centerX;
        y = centerY;
      }
    }
  }
  // Convert absolute pixel positions to percentages based on the reference dimensions
  const xPercent = (x / refTileWidth) * 100;
  const yPercent = (y / refTileHeight) * 100;
  return {
    left: `${xPercent}%`,
    top: `${yPercent}%`
  };

};