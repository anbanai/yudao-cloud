package cn.iocoder.yudao.module.trade.controller.admin.notify.logistics;

import cn.iocoder.yudao.framework.tenant.core.aop.TenantIgnore;
import cn.iocoder.yudao.module.trade.controller.notify.logistics.vo.SfRoutePushReqVO;
import cn.iocoder.yudao.module.trade.controller.notify.logistics.vo.SfRoutePushRespVO;
import cn.iocoder.yudao.module.trade.service.logistics.SfRoutePushService;
import jakarta.annotation.Resource;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.security.PermitAll;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@RestController
@RequestMapping("/trade/logistics/sf/callback")
public class SfRoutePushController {

    @Resource private SfRoutePushService service;
    @Resource private ObjectMapper objectMapper;
    @Value("${yudao.trade.logistics.sf.callback-token:}")
    private String callbackToken;

    @PostMapping("/route")
    @PermitAll
    @TenantIgnore
    public ResponseEntity<?> routePush(@RequestParam(value = "token", required = false) String token,
                                       @RequestParam(value = "content", required = false) String content,
                                       @RequestBody(required = false) String body,
                                       @RequestHeader(value = "Content-Type", required = false) String contentType) {
        boolean xmlCallback = isXmlCallback(content, body, contentType);
        if (!validToken(token)) {
            log.warn("[routePush][拒绝未通过鉴权的顺丰路由推送]");
            return callbackResponse(xmlCallback, false);
        }
        try {
            SfRoutePushReqVO request = parseRequest(content, body, contentType);
            service.process(request);
            return callbackResponse(xmlCallback, true);
        } catch (Exception exception) {
            log.warn("[routePush][顺丰路由推送处理失败: {}]", exception.getMessage());
            return callbackResponse(xmlCallback, false);
        }
    }

    private boolean isXmlCallback(String content, String body, String contentType) {
        if (contentType != null && (contentType.contains(MediaType.APPLICATION_FORM_URLENCODED_VALUE)
                || contentType.contains(MediaType.APPLICATION_XML_VALUE) || contentType.contains("text/xml"))) {
            return true;
        }
        String payload = content != null ? content : body;
        return payload != null && payload.stripLeading().startsWith("<");
    }

    /** SF's route-push protocol expects an XML acknowledgement so it can stop retrying accepted batches. */
    private ResponseEntity<?> callbackResponse(boolean xmlCallback, boolean success) {
        if (xmlCallback) {
            String head = success ? "OK" : "ERR";
            String response = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                    + "<Response service=\"RoutePushService\"><Head>" + head + "</Head></Response>";
            return ResponseEntity.ok().contentType(MediaType.APPLICATION_XML).body(response);
        }
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
                .body(success ? SfRoutePushRespVO.success() : SfRoutePushRespVO.failure());
    }

    /** SF can push JSON directly or form-urlencoded content containing its XML RouteService envelope. */
    private SfRoutePushReqVO parseRequest(String content, String body, String contentType) throws Exception {
        String payload = content != null ? content : body;
        if (payload == null || payload.isBlank()) throw new IllegalArgumentException("顺丰推送报文为空");
        if (payload.stripLeading().startsWith("<") || (contentType != null && contentType.contains("xml"))) {
            return parseXml(payload);
        }
        return objectMapper.readValue(payload, SfRoutePushReqVO.class);
    }

    private SfRoutePushReqVO parseXml(String xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        var document = factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        NodeList routeNodes = document.getElementsByTagName("WaybillRoute");
        List<SfRoutePushReqVO.Route> routes = new ArrayList<>();
        for (int i = 0; i < routeNodes.getLength(); i++) {
            Node node = routeNodes.item(i);
            if (!(node instanceof Element element)) continue;
            SfRoutePushReqVO.Route route = new SfRoutePushReqVO.Route();
            route.setMailno(xmlField(element, "mailno"));
            route.setAcceptAddress(xmlField(element, "acceptAddress"));
            route.setReasonName(xmlField(element, "reasonName"));
            route.setOrderid(xmlField(element, "orderid"));
            route.setAcceptTime(xmlField(element, "acceptTime"));
            route.setRemark(xmlField(element, "remark"));
            route.setOpCode(xmlField(element, "opCode"));
            route.setId(xmlField(element, "id"));
            route.setReasonCode(xmlField(element, "reasonCode"));
            route.setFirstStatusCode(xmlField(element, "firstStatusCode"));
            route.setFirstStatusName(xmlField(element, "firstStatusName"));
            route.setSecondaryStatusCode(xmlField(element, "secondaryStatusCode"));
            route.setSecondaryStatusName(xmlField(element, "secondaryStatusName"));
            routes.add(route);
        }
        SfRoutePushReqVO.Body requestBody = new SfRoutePushReqVO.Body();
        requestBody.setWaybillRoute(routes);
        SfRoutePushReqVO request = new SfRoutePushReqVO();
        request.setBody(requestBody);
        return request;
    }

    private static String xmlField(Element element, String name) {
        if (element.hasAttribute(name)) return element.getAttribute(name);
        NodeList values = element.getElementsByTagName(name);
        return values.getLength() == 0 ? null : values.item(0).getTextContent();
    }

    private boolean validToken(String token) {
        if (callbackToken == null || callbackToken.length() < 16) {
            log.warn("[routePush][拒绝未通过鉴权的顺丰路由推送：未配置回调 token，请设置 SF_LOGISTICS_CALLBACK_TOKEN 环境变量（至少 16 位）]");
            return false;
        }
        if (token == null || !MessageDigest.isEqual(callbackToken.getBytes(StandardCharsets.UTF_8),
                token.getBytes(StandardCharsets.UTF_8))) {
            log.warn("[routePush][拒绝未通过鉴权的顺丰路由推送：请求 token 缺失或不匹配，请确认顺丰推送地址已追加 ?token=]");
            return false;
        }
        return true;
    }
}
