import { ColorToRgb } from "../lobby/ColorParser.ts";
import { patch } from "../util/fetchers.ts";
import '../static/css/game/game.css'
import MatchTile, { emptyTile, killEagle } from '../interfaces/MatchTile.ts'
import Player from '../interfaces/Player.ts'
import Match from "../interfaces/Match.ts";
import SalmonMatch, {getSalmonImage} from "../interfaces/SalmonMatch.ts";
import { JSX } from "react";
import { Phase } from "../interfaces/Phase.ts";
import ConfirmModal from "../util/ConfirmModal.tsx";
import { ValidMove } from "./calculateValidMoves.ts";
import Coordinate, {isSameCell, isPlayableCoordinate} from "../interfaces/Coordinate.ts";

export const GRID_WIDTH = 3;
export const GRID_HEIGHT = 6;
export const coordToIndex = (x: number, y: number) => { return (GRID_HEIGHT - 1 - y) * GRID_WIDTH + x; };
export type GridCell = {tile: MatchTile, salmons: SalmonMatch[]};

export const handleTileClick = (tile:MatchTile, myPlayer:Player, match:Match, setSelectedTile: (tile: MatchTile | null) => void, setSelectedSalmon: (salmon: SalmonMatch | null) => void) => {
    if (myPlayer.id === match.actualPlayerId && match.phase === Phase.TILES) {
        setSelectedTile(tile);
        setSelectedSalmon(null);
    }
}

export const handleSalmonClick = (salmon: SalmonMatch, myPlayer: Player | null, match: Match, setSelectedSalmon: (salmon: SalmonMatch | null) => void) => {
    if (myPlayer?.id === match.actualPlayerId && myPlayer?.id === salmon.playerId && match.phase === Phase.MOVING)
        setSelectedSalmon(salmon);
    else
        setSelectedSalmon(null);
}

export const changephase = async(match:Match, jwt:string, myPlayerId:number) => {
    try {
        const responseChangePhase = await patch(`/api/v1/matches/${match.id}/changephase/${myPlayerId}`, jwt)
        if (!responseChangePhase.ok) {
            const errorData = await responseChangePhase.json();
            alert(errorData.error || errorData.message);
            console.log("Error changing phase.", responseChangePhase.status);
        }            
    } catch (error:any) {
        console.log("Error changing phase from catch.", error)
        throw error.message;
    }
};

export const passTurn = async (match:Match, jwt:string, myPlayer:Player) => {
    await patch(`/api/v1/players/${myPlayer.id}/energy`, jwt);
    await changephase(match, jwt, myPlayer.id);
};

export const updateTilePosition = async (tile:MatchTile, x:number, y:number, jwt:string, actualPlayerId:number|undefined, myPlayerId:number, match:Match) => {
    if (match.phase === Phase.TILES && actualPlayerId === myPlayerId) {
        try {
        const response = await patch(`/api/v1/matchTiles/${tile.id}`, jwt, { x, y, orientation: tile.orientation });
        if (!response.ok) {
            const errorData = await response.json();
            alert(errorData.message);
            console.log("Error positioning tile:", response.status);
        }
        return response;
    } catch (error) {
        console.error('Error updating tile position:', error);
        throw error; 
    }
    }
    else alert("Now it's salmon moving phase!")
};

export const indexToCoords = (index: number) => ({ x: index % GRID_WIDTH, y: GRID_HEIGHT - 1 - Math.floor(index / GRID_WIDTH) });

export interface HandleUpdateTilePositionConfig {jwt: string; index: number; selectedSalmon: SalmonMatch | null;
    setSelectedTile: (tile: MatchTile | null) => void; selectedTile: MatchTile | null; match: Match; 
    actualPlayerId: number | undefined; myPlayerId: number; matchTilesNoCoordinate?: MatchTile[];
}

export async function handleUpdateTilePosition(config: HandleUpdateTilePositionConfig) {
    const {
        jwt, index, selectedSalmon, setSelectedTile, selectedTile, match, actualPlayerId, myPlayerId, matchTilesNoCoordinate
    } = config;

    const {x, y} = indexToCoords(index)
    let updateTilePositionResponse;
    if (selectedSalmon === null) {
        const tileToPlace = selectedTile || (matchTilesNoCoordinate && matchTilesNoCoordinate.length > 0 ? matchTilesNoCoordinate[0] : null);
        if (tileToPlace) {
            updateTilePositionResponse = await updateTilePosition(tileToPlace, x, y, jwt, actualPlayerId, myPlayerId, match);
        }
        setSelectedTile(null);
        if (updateTilePositionResponse != null && updateTilePositionResponse.ok && match.phase === Phase.TILES) await changephase(match, jwt, myPlayerId);
    }
};

export const handleRotateTile = async (tile: MatchTile, jwt: string) => {
    const currentOrientation = tile.orientation ?? 0;
    const newOrientation = (currentOrientation + 1) % 6;
    try {
        const response = await patch(`/api/v1/matchTiles/${tile.id}/rotate`, jwt, { rotation: newOrientation });
        if (response && !response.ok) {
            console.error('Error rotating tile:', new Error('Error rotating tile'));
        }
    } catch (error) {
        console.error('Error rotating tile:', error);
    }
};

export const getRotationStyle = (tile:MatchTile) => {
    if (!tile)
        return {};
    return {
        transform: `rotate(${tile.orientation * 60}deg)` // If orientation goes from 0 to 6, rotates in 60 degrees increments
    };
};

function getValidIndex(coordinate: Coordinate | null): number | null {
    if (!coordinate) return null;
    const { x, y } = coordinate;
    if (y < 0 || y >= GRID_HEIGHT || x < 0 || x >= GRID_WIDTH) return null;
    return coordToIndex(x, y);
}

export function buildGridFromSnapshot(tiles: MatchTile[], salmons: SalmonMatch[]): GridCell[] {
    const grid: GridCell[] = Array.from({ length: 18 }, () => ({tile: emptyTile, salmons: []}));
    tiles.forEach(tile => {
        const index = getValidIndex(tile.coordinate);
        if (index === null) return;
        grid[index].tile = tile;
    });
    salmons.forEach(salmon => {
        const index = getValidIndex(salmon.coordinate);
        if (index === null) return;
        grid[index].salmons.push(salmon);
    });
    return grid;
}

export const updateGridWithTile = (prevGrid: GridCell[], updatedTile: MatchTile): GridCell[] => {
  const index = getValidIndex(updatedTile.coordinate);
  const newGrid = [...prevGrid];
  if (index === null) return newGrid;
  newGrid[index] = {
    ...newGrid[index],
    tile: updatedTile,
  };
  return newGrid;
};

export interface HistoryState { salmons: SalmonMatch[], matchTiles: MatchTile[], energy: number };
export type PendingMove = { salmonId: number, x: number, y: number, enterSpawn?: boolean };
export interface ConfirmMovementBatchConfig {pendingMoves: PendingMove[]; jwt: string; match: Match;
    myPlayerId: number; initialState: HistoryState; restoreSnapshot: (state: HistoryState) => void; clearPath: () => void;
}

async function retryChangePhase(match: Match, jwt: string, myPlayerId: number, remaining = 3): Promise<void> {
    try {
        await changephase(match, jwt, myPlayerId);
    } catch (error) {
        console.warn("Retry changephase failed:", error);
        if (remaining <= 1) {
            alert("Persistent network failure. Movement was saved, reload to continue.");
            return;
        }
        await new Promise(resolve => setTimeout(resolve, 1000));
        await retryChangePhase(match, jwt, myPlayerId, remaining - 1);
    }
}

export async function confirmMovementBatch(config: ConfirmMovementBatchConfig) {
    const {pendingMoves, jwt, match, myPlayerId, initialState, restoreSnapshot, clearPath} = config;

    let moveBatchSuccess = false;
    try {
        const response = await patch(`/api/v1/salmonMatches/move-batch/${match.id}`, jwt, pendingMoves);
        if (!response.ok) throw new Error(await response.text());
        moveBatchSuccess = true;
        await changephase(match, jwt, myPlayerId);
    } catch (error: any) {
        console.error("Error in confirmation sequence:", error);
        // CASE A: Failed the first thing we sent. The backend is clean, we can do a safe rollback.
        if (!moveBatchSuccess) {
            alert("Movement could not be processed. Restoring position...");
            restoreSnapshot(initialState); 
        } 
        // CASE B: All was saved, but changePhase failed. We retry.
        else
            await retryChangePhase(match, jwt, myPlayerId);
    }
    finally {
        clearPath();
    }
};

export const handleNoMoves = (myPlayer: Player, match: Match, jwt: string, history: any[], 
        visible: boolean, setVisible: (visible: boolean) => void, handleConfirmBatch: () => void) => {
    if (history.length === 0)
        void passTurn(match, jwt, myPlayer);
    else 
        ConfirmModal({ visible: visible, setVisible: setVisible, onConfirm: handleConfirmBatch});
};

// onGridClickWrapper Helpers

export const setPlayerEnergy = (players: Player[], playerId: number, energy: number) => players.map(p => p.id === playerId ? { ...p, energy } : p);

export const buildUpdatedSalmon = (selectedSalmon: SalmonMatch, move: any, x: number, y: number) => {
    const newSalmonsNumber = Math.max(0, selectedSalmon.salmonsNumber - move.salmonLoss);
    const newImage = getSalmonImage(selectedSalmon.salmon.image, newSalmonsNumber);
    return { ...selectedSalmon, salmonsNumber: newSalmonsNumber, salmon: { ...selectedSalmon.salmon, image: newImage }, coordinate: { x, y } };
};

export const isActiveSalmonOf = (salmon: SalmonMatch, playerId: number) => salmon.playerId === playerId && salmon.salmonsNumber > 0 && isPlayableCoordinate(salmon.coordinate);

const isJumpedCell = (coordinate: Coordinate, move: ValidMove) => !!move.jumpedCoords && coordinate.x === Number(move.jumpedCoords.x) && coordinate.y === Number(move.jumpedCoords.y);

const isEagleKillZone = (coordinate: Coordinate, finalX: number, finalY: number, move: ValidMove) => isSameCell(coordinate, finalX, finalY) || isJumpedCell(coordinate, move);

export const updateMatchTile = (t: MatchTile, finalCoordinate: Coordinate, exitCoord: Coordinate, move: ValidMove) => {
    const newT = { ...t };
    if (!newT.coordinate) return newT;
    const coordinate = newT.coordinate
    // 1. Remove salmon from exit
    if (isSameCell(coordinate, exitCoord.x, exitCoord.y)) newT.salmonsNumber = Number(newT.salmonsNumber) - 1;
    // 2. Add salmon to destination
    if (isSameCell(coordinate, finalCoordinate.x, finalCoordinate.y)) newT.salmonsNumber = Number(newT.salmonsNumber) + 1;
    // 3. Kill eagle if it's the destination or the jumped square
    if (isEagleKillZone(coordinate, finalCoordinate.x, finalCoordinate.y, move)) killEagle(newT);
    return newT;
};

const getBackendX = (move: any, selectedSalmon: any, x: number) => move.isJump && Math.abs(move.x - selectedSalmon.coordinate?.x) === 2 ? move.jumpedCoords!.x : x;

export const buildPendingMove = (salmonId: any, x: number, y: number, move: any, selectedSalmon: any, round: number) => {
    const backendY = move.isJump ? y - 1 : y;
    if (x === 1 && y === 5 && round >= 6) return { salmonId, x, y: backendY, enterSpawn: true };
    return { salmonId, x: getBackendX(move, selectedSalmon, x), y: backendY };
};
