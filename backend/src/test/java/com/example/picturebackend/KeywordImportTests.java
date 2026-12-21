package com.example.picturebackend;

import com.example.picturebackend.controller.PictureController;
import com.example.picturebackend.controller.PictureImportController;
import com.example.picturebackend.exception.BusinessException;
import com.example.picturebackend.manager.RemoteImageFetcher;
import com.example.picturebackend.model.entity.User;
import com.example.picturebackend.service.UserService;
import com.example.picturebackend.common.ResultUtils;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import java.nio.charset.StandardCharsets;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class KeywordImportTests {
    @Test void adminSearchDeduplicatesAndNumbersResults() {
        RemoteImageFetcher fetcher = mock(RemoteImageFetcher.class);
        UserService users = mock(UserService.class);
        PictureController pictures = mock(PictureController.class);
        PictureImportController controller = new PictureImportController(fetcher, pictures, users);
        MockHttpServletRequest request = new MockHttpServletRequest();
        User user = new User();
        when(users.getLoginUser(request)).thenReturn(user);
        PictureImportController.ImportRequest body = new PictureImportController.ImportRequest();
        body.setSearchText("green & blue");
        body.setNamePrefix("Ocean");
        body.setCount(2);
        assertThrows(BusinessException.class, () -> controller.batch(body, request));
        verifyNoInteractions(fetcher);
        when(users.isAdmin(user)).thenReturn(true);
        String html = "<a class='iusc' m='{\"murl\":\"https://example.org/a.png\"}'></a>"
                + "<div class='imgpt'><img src='https://example.org/a.png'><img src='https://example.org/b.png'></div>";
        when(fetcher.fetch(startsWith("https://cn.bing.com/images/async?q=green%20%26%20blue"), anyInt()))
                .thenReturn(html.getBytes(StandardCharsets.UTF_8));
        when(fetcher.fetch(startsWith("https://example.org/"), anyInt())).thenReturn(new byte[]{1});
        when(pictures.uploadPicture(any(), isNull(), isNull(), anyString(), isNull(), isNull(), isNull(), eq(request)))
                .thenReturn(ResultUtils.success(null));
        assertEquals(2, controller.uploadBatch(body, request).getData());
        for (String name : new String[]{"Ocean1", "Ocean2"}) {
            verify(pictures).uploadPicture(any(), isNull(), isNull(), eq(name), isNull(), isNull(), isNull(), eq(request));
        }
        body.setCount(31);
        assertThrows(BusinessException.class, () -> controller.batch(body, request));
    }
}
