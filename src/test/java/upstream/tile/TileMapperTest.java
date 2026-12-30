package upstream.tile;

import upstream.match.Match;
import upstream.match.MatchService;
import upstream.tile.dto.TileDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TileMapperTest {

    @Mock
    private MatchService matchService;

    private TileMapper mapper;

    @BeforeEach
    void setUp() {
        mapper = new TileMapperImpl();
        mapper.matchService = matchService;
    }

    @Test
    void testToDTO_NullAndNonNull() {
        assertNull(mapper.toDTO((Tile) null));

        Tile tile = new Tile();
        tile.setId(1);
        Match match = new Match();
        match.setId(10);
        tile.setMatch(match);

        TileDTO dto = mapper.toDTO(tile);
        assertNotNull(dto);
        assertEquals(1, dto.getId());
        assertEquals(10, dto.getMatchId());
    }

    @Test
    void testToEntity_NullAndNonNull() {
        assertNull(mapper.toEntity((TileDTO) null));

        Match match = new Match();
        match.setId(10);
        when(matchService.findById(10)).thenReturn(match);

        TileDTO dto = new TileDTO();
        dto.setId(1);
        dto.setMatchId(10);

        Tile entity = mapper.toEntity(dto);
        assertNotNull(entity);
        assertEquals(1, entity.getId());
        assertEquals(match, entity.getMatch());
    }

    @Test
    void testLists() {
        assertNull(mapper.toDTOList(null));
        assertTrue(mapper.toDTOList(Collections.emptyList()).isEmpty());

        Tile tile = new Tile();
        tile.setId(1);
        List<TileDTO> dtoList = mapper.toDTOList(List.of(tile));
        assertEquals(1, dtoList.size());

        assertNull(mapper.toEntityList(null));
        assertTrue(mapper.toEntityList(Collections.emptyList()).isEmpty());

        TileDTO dto = new TileDTO();
        dto.setId(1);
        List<Tile> entityList = mapper.toEntityList(List.of(dto));
        assertEquals(1, entityList.size());
    }

    @Test
    void testMapMatch() {
        assertNull(mapper.mapMatch(null));

        Match match = new Match();
        when(matchService.findById(5)).thenReturn(match);
        assertEquals(match, mapper.mapMatch(5));
    }

}