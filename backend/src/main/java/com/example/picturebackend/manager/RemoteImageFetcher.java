package com.example.picturebackend.manager;

import com.example.picturebackend.exception.*;
import org.apache.http.client.config.RequestConfig;
import org.apache.http.client.methods.*;
import org.apache.http.impl.client.*;
import org.apache.http.impl.conn.SystemDefaultDnsResolver;
import org.springframework.stereotype.Component;
import java.io.*;
import java.net.*;

/**
 * 安全地下载公网图片（URL 导入、AI 服务返回的图片链接）。
 *
 * <p>防 SSRF 的关键点：只允许 http/https、禁止带用户信息和片段、只允许 80/443 端口；
 * DNS 解析在连接层完成，每个解析出的 IP 都必须是公网地址（私网、���回、链路本地、组播、
 * 保留段一律拒绝），且禁止重定向与重试，避免利用跳转绕过检查。</p>
 */
@Component
public class RemoteImageFetcher {
    /**
     * 下载并返回字节，超过 max 字节立即中止。
     *
     * @throws com.example.picturebackend.exception.BusinessException 链接非法、非公网、下载失败或超限
     */
    public byte[] fetch(String address,int max){
        try {
            URI uri=new URI(address);
            ThrowUtils.throwIf(uri.getHost()==null || uri.getUserInfo()!=null || uri.getFragment()!=null
                || !("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                || (uri.getPort()!=-1 && uri.getPort()!=80 && uri.getPort()!=443),ErrorCode.PARAMS_ERROR,"仅支持公网 HTTP/HTTPS 链接");
            // 自定义 DNS 解析器：解析出的每个地址都必须通过 isPublicAddress 校验，否则直接失败
            try(CloseableHttpClient client=HttpClients.custom().disableRedirectHandling().disableAutomaticRetries()
                .setDnsResolver(host->{InetAddress[] addresses=SystemDefaultDnsResolver.INSTANCE.resolve(host);
                    for(InetAddress ip:addresses){byte[] b=ip.getAddress();
                        if(!isPublicAddress(ip,b))
                            throw new UnknownHostException("禁止访问非公网地址");
                    }return addresses;})
                .setDefaultRequestConfig(RequestConfig.custom().setConnectTimeout(5000).setSocketTimeout(10000).setConnectionRequestTimeout(5000).build()).build()){
                HttpGet get=new HttpGet(uri);get.setHeader("User-Agent","CloudGallery/1.0");
                try(CloseableHttpResponse response=client.execute(get)){
                    ThrowUtils.throwIf(response.getStatusLine().getStatusCode()!=200 || response.getEntity()==null,ErrorCode.PARAMS_ERROR,"下载失败，暂不支持重定向链接");
                    ThrowUtils.throwIf(response.getEntity().getContentLength()>max,ErrorCode.PARAMS_ERROR,"远程文件过大");
                    // Content-Length 可能缺失或不实，所以边读边累计，超限立即中断
                    try(InputStream in=response.getEntity().getContent();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                        byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){
                            ThrowUtils.throwIf(out.size()+n>max,ErrorCode.PARAMS_ERROR,"远程文件过大");out.write(buf,0,n);
                        }return out.toByteArray();
                    }
                }
            }
        }catch(BusinessException e){throw e;}catch(Exception e){throw new BusinessException(ErrorCode.PARAMS_ERROR,"无法下载该公网链接");}
    }
    /**
     * 判断一个 IP 是否为可直接访问的公网单播地址。
     * IPv6 只放行 2000::/3 全局单播，并排除文档段与 6to4；IPv4 排除私网、环回、链路本地、
     * CGNAT（100.64/10）、文档段、基准测试等保留地址。
     */
    public static boolean isPublicAddress(InetAddress ip,byte[] b){
        if(ip.isAnyLocalAddress()||ip.isLoopbackAddress()||ip.isLinkLocalAddress()||ip.isSiteLocalAddress()||ip.isMulticastAddress())return false;
        if(b.length==16){
            // 只允许全局单播：拒绝 ULA、链路本地、IPv4 映射地址以及过渡/文档段
            return (b[0]&0xe0)==0x20 && !(b[0]==0x20&&b[1]==0x01&&((b[2]&0xf8)==0x00||(b[2]&255)==0x0d))
                    && !(b[0]==0x20&&b[1]==0x02);
        }
        int a=b[0]&255,c=b[1]&255,d=b[2]&255;
        return a!=0 && a!=10 && a!=127 && a<224
                && !(a==100&&c>=64&&c<=127)
                && !(a==169&&c==254)
                && !(a==172&&c>=16&&c<=31)
                && !(a==192&&(c==0||c==2||c==88||c==168))
                && !(a==198&&(c==18||c==19||c==51))
                && !(a==203&&c==0&&d==113);
    }
}
