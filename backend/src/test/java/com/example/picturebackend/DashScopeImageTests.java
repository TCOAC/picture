package com.example.picturebackend;

import com.example.picturebackend.manager.RemoteImageFetcher;
import com.example.picturebackend.model.entity.User;
import com.example.picturebackend.service.DashScopeImageClient;
import com.example.picturebackend.service.UserService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.*;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.web.client.RestTemplate;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

@SpringBootTest(properties = {"app.ai.provider=dashscope", "app.ai.dashscope-key=test-only"})
@ActiveProfiles("test")
@AutoConfigureMockMvc
class DashScopeImageTests {
    private static final String BASE = "https://dashscope.aliyuncs.com/api/v1";
    private static final String SUBMIT = BASE + "/services/aigc/image2image/image-synthesis";
    private static final String TASK = BASE + "/tasks/task-1";
    private static final String RESULT = "https://example.org/generated.png";
    @Autowired DashScopeImageClient client;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired UserService users;
    @MockBean RemoteImageFetcher fetcher;
    private MockRestServiceServer server;
    private MockHttpSession session;
    private String id;

    @BeforeEach
    void setup() throws Exception {
        server = MockRestServiceServer.bindTo((RestTemplate) ReflectionTestUtils.getField(client, "http")).build();
        User user = new User();
        user.setUserAccount("wan_" + UUID.randomUUID().toString().substring(0, 12).replace("-", ""));
        user.setUserName("owner");
        user.setUserRole("user");
        user.setUserPassword(users.getEncryptPassword("test-pass-123"));
        assertTrue(users.save(user));
        session = (MockHttpSession) mvc.perform(post("/user/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"userAccount\":\"" + user.getUserAccount() + "\",\"userPassword\":\"test-pass-123\"}"))
                .andReturn().getRequest().getSession(false);
        id = upload(512);
    }

    private byte[] png(int side) throws Exception {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(side, side, BufferedImage.TYPE_INT_RGB), "png", buffer);
        return buffer.toByteArray();
    }

    private JsonNode data(RequestBuilder request) throws Exception {
        JsonNode body = mapper.readTree(mvc.perform(request).andReturn().getResponse().getContentAsByteArray());
        assertEquals(0, body.get("code").asInt(), body.path("message").asText());
        return body.get("data");
    }

    private String upload(int side) throws Exception {
        return data(multipart("/picture/upload").file(new MockMultipartFile("file", "base.png", "image/png",
                png(side))).session(session)).get("id").asText();
    }

    private RequestBuilder edit() {
        return post("/picture/ai/edit").session(session).contentType(MediaType.APPLICATION_JSON)
                .content("{\"id\":\"" + id + "\",\"prompt\":\"blue\"}");
    }

    private void expectSubmit(Double expectedEdgeScale) throws Exception {
        boolean expand = expectedEdgeScale != null;
        org.springframework.test.web.client.ResponseActions submission = server.expect(requestTo(SUBMIT))
                .andExpect(method(HttpMethod.POST)).andExpect(header("Authorization", "Bearer test-only"))
                .andExpect(header("X-DashScope-Async", "enable"))
                .andExpect(jsonPath("$.model").value("wanx2.1-imageedit"))
                .andExpect(jsonPath("$.input.base_image_url").value("data:image/png;base64," +
                        Base64.getEncoder().encodeToString(png(512))))
                .andExpect(jsonPath("$.parameters.n").value(1))
                .andExpect(jsonPath("$.input.function").value(expand ? "expand" : "description_edit"));
        if (expand) {
            for (String side : new String[]{"top", "bottom", "left", "right"}) {
                submission.andExpect(jsonPath("$.parameters." + side + "_scale").value(expectedEdgeScale));
            }
        } else {
            submission.andExpect(jsonPath("$.input.prompt").value("blue"))
                    .andExpect(jsonPath("$.parameters.top_scale").doesNotExist());
        }
        submission.andRespond(withSuccess("{\"output\":{\"task_id\":\"task-1\"}}", MediaType.APPLICATION_JSON));
    }

    private void poll(String status) {
        server.expect(requestTo(TASK)).andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer test-only"))
                .andRespond(withSuccess("{\"output\":{\"task_status\":\"" + status +
                        "\",\"results\":[{\"url\":\"" + RESULT + "\"}]}}", MediaType.APPLICATION_JSON));
    }

    @Test
    void editPollsAndUpdatesPicture() throws Exception {
        expectSubmit(null);
        poll("RUNNING");
        poll("SUCCEEDED");
        when(fetcher.fetch(eq(RESULT), anyInt())).thenReturn(png(600));
        assertEquals(600, data(edit()).path("picWidth").asInt());
        server.verify();
    }

    @ParameterizedTest
    @CsvSource({"1.25, 1.125, 640", "1.5, 1.25, 768", "2.0, 1.5, 1024"})
    void expansionPreviewPreservesOriginal(double scale, double edgeScale, int side) throws Exception {
        expectSubmit(edgeScale);
        poll("SUCCEEDED");
        when(fetcher.fetch(eq(RESULT), anyInt())).thenReturn(png(side));
        String task = data(post("/picture/ai/outpaint/task").session(session).contentType(MediaType.APPLICATION_JSON)
                .content("{\"id\":\"" + id + "\",\"scale\":" + scale + ",\"preview\":true}")).get("taskId").asText();
        for (int i = 0; i < 100; i++) {
            JsonNode state = data(get("/picture/ai/outpaint/task").param("taskId", task).session(session));
            if ("SUCCEEDED".equals(state.path("status").asText())) {
                assertArrayEquals(png(side), Base64.getDecoder().decode(state.get("preview").asText()));
                assertEquals(512, data(get("/picture/get/vo").param("id", id).session(session)).get("picWidth").asInt());
                server.verify();
                return;
            }
            assertNotEquals("FAILED", state.path("status").asText());
            Thread.sleep(50);
        }
        fail("Timed out waiting for preview");
    }

    @Test
    void failedTaskDoesNotReplaceOriginal() throws Exception {
        expectSubmit(null);
        poll("FAILED");
        assertNotEquals(0, mapper.readTree(mvc.perform(edit()).andReturn().getResponse().getContentAsByteArray())
                .get("code").asInt());
        assertEquals(512, data(get("/picture/get/vo").param("id", id).session(session)).get("picWidth").asInt());
        verifyNoInteractions(fetcher);
        server.verify();
    }

    @Test
    void indicatesArrearsWithoutReturningTheProviderBody() throws Exception {
        server.expect(requestTo(SUBMIT)).andRespond(withStatus(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"code\":\"Arrearage\",\"message\":\"private provider details\"}"));
        JsonNode error = mapper.readTree(mvc.perform(edit()).andReturn().getResponse().getContentAsByteArray());
        assertNotEquals(0, error.get("code").asInt());
        assertTrue(error.path("message").asText().contains("账户欠费"));
        assertFalse(error.toString().contains("private provider details"));
        verifyNoInteractions(fetcher);
        server.verify();
    }

    @Test
    void rejectsSmallImagesBeforeSubmitting() throws Exception {
        id = upload(511);
        assertTrue(mvc.perform(edit()).andReturn().getResponse().getContentAsString().contains("512"));
        server.verify();
    }
}
