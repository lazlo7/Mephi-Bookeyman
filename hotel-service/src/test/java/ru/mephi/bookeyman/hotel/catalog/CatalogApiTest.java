package ru.mephi.bookeyman.hotel.catalog;

import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import ru.mephi.bookeyman.common.JwtSupport;
import ru.mephi.bookeyman.hotel.catalog.CatalogDtos.CreateHotel;
import ru.mephi.bookeyman.hotel.catalog.CatalogDtos.CreateRoom;

@SpringBootTest(properties = {"eureka.client.enabled=false", "JWT_SECRET=" + CatalogApiTest.SECRET})
@AutoConfigureMockMvc
class CatalogApiTest {
    static final String SECRET = "MTIzNDU2Nzg5MDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTI=";
    private static final String HOTELS = "/api/hotels";
    private static final String ROOMS = "/api/rooms";
    private static final String ADMIN = bearer("ADMIN");
    private static final String USER = bearer("USER");

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired HotelRepository hotels;
    @Autowired RoomRepository rooms;

    @BeforeEach
    void reset() {
        rooms.deleteAllInBatch();
        hotels.deleteAllInBatch();
    }

    @Test
    void adminManagesHotelAndUserCanReadIt() throws Exception {
        long id = create(HOTELS, new CreateHotel("Park", "Main Street"));
        send(
                        ADMIN,
                        patch(HOTELS + "/{id}", id)
                                .contentType(APPLICATION_JSON)
                                .content("{\"name\":\"Plaza\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.address").value("Main Street"));
        send(USER, get(HOTELS + "/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Plaza"));
        send(ADMIN, delete(HOTELS + "/{id}", id)).andExpect(status().isNoContent());
        send(USER, get(HOTELS + "/{id}", id)).andExpect(status().isNotFound());
    }

    @Test
    void unavailableRoomIsVisibleOnlyToAdmin() throws Exception {
        long hotel = create(HOTELS, new CreateHotel("Inn", "Center"));
        long id = create(ROOMS, new CreateRoom(hotel, "101", null));
        String path = ROOMS + "/" + id;
        send(USER, get(path))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.timesBooked").value(0));
        send(
                        ADMIN,
                        patch(path)
                                .contentType(APPLICATION_JSON)
                                .content(
                                        """
                {"number":"102","available":false,"timesBooked":100}
                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.timesBooked").value(0));
        send(USER, get(ROOMS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty());
        send(USER, get(ROOMS).param("available", "false")).andExpect(status().isForbidden());
        send(USER, get(path)).andExpect(status().isForbidden());
        send(ADMIN, get(ROOMS).param("available", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].number").value("102"));
        send(ADMIN, delete(path)).andExpect(status().isNoContent());
        send(ADMIN, get(path)).andExpect(status().isNotFound());
        send(ADMIN, delete(HOTELS + "/{id}", hotel)).andExpect(status().isNoContent());
    }

    @Test
    void numberIsUniqueWithinHotelAndHotelCannotBeDeletedWithRooms() throws Exception {
        long first = create(HOTELS, new CreateHotel("Park", "East"));
        long second = create(HOTELS, new CreateHotel("Plaza", "West"));
        create(ROOMS, new CreateRoom(first, "101", true));
        create(ROOMS, new CreateRoom(second, "101", true));
        long other = create(ROOMS, new CreateRoom(first, "102", true));

        send(
                        ADMIN,
                        post(ROOMS)
                                .contentType(APPLICATION_JSON)
                                .content(
                                        json.writeValueAsBytes(
                                                new CreateRoom(first, " 101 ", true))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
        send(
                        ADMIN,
                        patch(ROOMS + "/{id}", other)
                                .contentType(APPLICATION_JSON)
                                .content("{\"number\":\"101\"}"))
                .andExpect(status().isConflict());
        send(ADMIN, delete(HOTELS + "/{id}", first)).andExpect(status().isConflict());
        send(USER, get(ROOMS).param("hotelId", Long.toString(first)).param("sort", "number,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].number").value("102"));
    }

    @Test
    void hotelListCombinesFiltersSortAndPagination() throws Exception {
        create(HOTELS, new CreateHotel("Park West", "London"));
        create(HOTELS, new CreateHotel("Park East", "London"));
        create(HOTELS, new CreateHotel("Park South", "Paris"));
        create(HOTELS, new CreateHotel("Inn", "London"));

        send(
                        USER,
                        get(HOTELS)
                                .param("name", "park")
                                .param("address", "LON")
                                .param("page", "1")
                                .param("size", "1")
                                .param("sort", "name,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(2))
                .andExpect(jsonPath("$.page.totalPages").value(2))
                .andExpect(jsonPath("$.content[0].name").value("Park East"));
    }

    @Test
    void responsesDistinguishUnauthenticatedAndForbidden() throws Exception {
        mvc.perform(get(HOTELS)).andExpect(status().isUnauthorized());
        send("Bearer invalid", get(ROOMS)).andExpect(status().isUnauthorized());
        send(
                        USER,
                        post(HOTELS)
                                .contentType(APPLICATION_JSON)
                                .content(json.writeValueAsBytes(new CreateHotel("Inn", "Center"))))
                .andExpect(status().isForbidden());
        send(
                        USER,
                        patch(ROOMS + "/1")
                                .contentType(APPLICATION_JSON)
                                .content("{\"available\":false}"))
                .andExpect(status().isForbidden());
        send(USER, delete(ROOMS + "/1")).andExpect(status().isForbidden());
    }

    @Test
    void rejectsInvalidInputAndUnknownHotels() throws Exception {
        send(
                        ADMIN,
                        post(HOTELS)
                                .contentType(APPLICATION_JSON)
                                .content("{\"name\":\" \",\"address\":\"A\"}"))
                .andExpect(status().isBadRequest());
        send(ADMIN, patch(ROOMS + "/1").contentType(APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        send(
                        ADMIN,
                        post(ROOMS)
                                .contentType(APPLICATION_JSON)
                                .content(json.writeValueAsBytes(new CreateRoom(999L, "101", true))))
                .andExpect(status().isNotFound());
        for (String query :
                new String[] {
                    "size=0", "size=101", "page=-1", "page=abc", "sort=password", "sort=number,bad"
                }) {
            send(USER, get(ROOMS + "?" + query))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.status").value(400));
        }
    }

    private ResultActions send(String token, MockHttpServletRequestBuilder request)
            throws Exception {
        return mvc.perform(request.header(AUTHORIZATION, token));
    }

    private long create(String path, Object body) throws Exception {
        var result =
                send(
                                ADMIN,
                                post(path)
                                        .contentType(APPLICATION_JSON)
                                        .content(json.writeValueAsBytes(body)))
                        .andExpect(status().isCreated())
                        .andReturn();
        return json.readTree(result.getResponse().getContentAsByteArray()).get("id").asLong();
    }

    private static String bearer(String role) {
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(JwtSupport.key(SECRET)));
        var claims =
                JwtClaimsSet.builder()
                        .issuer(JwtSupport.ISSUER)
                        .subject("test")
                        .expiresAt(Instant.now().plusSeconds(3600))
                        .claim("role", role)
                        .build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        return "Bearer "
                + encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
