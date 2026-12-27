package vn.watersort.assist;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Comprehensive mobile Ad SDK domain blocklist covering all 18 Ad SDKs
 * found in Sand Sorting Challenge (puzzle.sand.sort.challenge).
 * Matches exact domain or any subdomain (suffix match).
 */
final class AdDomains {
    private static final Set<String> BLOCKED = new HashSet<>(Arrays.asList(
            // Google AdMob / DoubleClick / AdSense
            "doubleclick.net",
            "googlesyndication.com",
            "googleadservices.com",
            "adservice.google.com",
            "pagead2.googlesyndication.com",
            "tpc.googlesyndication.com",
            "fundingchoicesmessages.google.com",
            "app-measurement.com",

            // AppLovin MAX
            "applovin.com",
            "applvn.com",

            // Unity Ads
            "unityads.unity3d.com",
            "ads.unity3d.com",
            "mediation.unity3d.com",
            "auction.unityads.unity3d.com",
            "webview.unityads.unity3d.com",
            "configv2.unityads.unity3d.com",
            "publisher-config.unityads.unity3d.com",
            "cdp.cloud.unity3d.com",

            // Pangle / ByteDance / TikTok Ads
            "pangolin-sdk-toutiao.com",
            "pangolin-sdk-toutiao-b.com",
            "pangle.io",
            "pglstatp-toutiao.com",
            "snssdk.com",
            "byteoversea.com",
            "ibytedtos.com",
            "tiktokv.com",
            "bytedance.com",

            // Mintegral / MBridge / Rayjump
            "mbridge.com",
            "mintegral.com",
            "rayjump.com",
            "mtgglobals.com",

            // Vungle / Liftoff
            "vungle.com",
            "liftoff.io",

            // IronSource / Supersonic
            "ironsrc.com",
            "supersonicads.com",
            "supersonic.com",
            "isprog.com",

            // InMobi
            "inmobi.com",
            "inmobicdn.net",

            // Moloco
            "moloco.com",
            "molocoads.com",

            // Fyber / Inneractive / Digital Turbine
            "fyber.com",
            "inner-active.mobi",
            "digitalturbine.com",

            // BidMachine / Appodeal
            "bidmachine.io",
            "appodeal.com",

            // PubMatic
            "pubmatic.com",

            // PubNative / Verve / HyBid
            "pubnative.net",
            "verve.com",
            "hybid.com",

            // Ogury
            "ogury.co",
            "ogury.com",
            "presage.io",

            // MobileFuse
            "mobilefuse.com",

            // Amazon APS / DTB
            "amazon-adsystem.com",
            "aax.amazon-adsystem.com",

            // Yandex Mobile Ads
            "ads.yandex.ru",
            "mobile.yandexadexchange.net",
            "an.yandex.ru",

            // Bigo Ads
            "bigo.sg",
            "bigosg.com",
            "ad-bigo.com",

            // Meta / Facebook Audience Network
            "an.facebook.com",
            "ads.facebook.com",
            "graph.facebook.com",

            // Chartboost / AdColony / Tapjoy / StartApp / Smaato / Criteo
            "chartboost.com",
            "adcolony.com",
            "tapjoy.com",
            "tapjoyads.com",
            "startappservice.com",
            "smaato.net",
            "criteo.com",
            "criteo.net",
            "rubiconproject.com",
            "openx.net",
            "casalemedia.com",
            "adnxs.com",
            "moatads.com",
            "doubleverify.com",
            "iasds01.com",
            "adsafeprotected.com",
            "adjoe.zone",
            "adjoe.io",

            // Attribution / Ad-tracking SDKs bundled in game
            "appsflyer.com",
            "appsflyersdk.com",
            "adjust.com",
            "adjust.io"
    ));

    static boolean isBlocked(String host) {
        if (host == null || host.isEmpty()) return false;
        String h = host.toLowerCase(Locale.ROOT);
        while (h.endsWith(".")) {
            h = h.substring(0, h.length() - 1);
        }
        if (BLOCKED.contains(h)) return true;
        int dot = h.indexOf('.');
        while (dot >= 0 && dot + 1 < h.length()) {
            h = h.substring(dot + 1);
            if (BLOCKED.contains(h)) return true;
            dot = h.indexOf('.');
        }
        return false;
    }

    static String parseDnsQname(byte[] data, int offset, int len) {
        int pos = offset + 12;
        int end = offset + len;
        if (pos >= end) return null;
        StringBuilder sb = new StringBuilder();
        while (pos < end) {
            int labelLen = data[pos] & 0xFF;
            if (labelLen == 0) break;
            if ((labelLen & 0xC0) != 0) return null;
            pos++;
            if (pos + labelLen > end) return null;
            if (sb.length() > 0) sb.append('.');
            for (int i = 0; i < labelLen; i++) {
                sb.append((char) (data[pos + i] & 0xFF));
            }
            pos += labelLen;
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    static byte[] buildNxDomainReply(byte[] pkt, int dnsOff, int dnsLen) {
        int qEnd = dnsOff + 12;
        int limit = dnsOff + dnsLen;
        while (qEnd < limit) {
            int l = pkt[qEnd] & 0xFF;
            qEnd++;
            if (l == 0) break;
            qEnd += l;
        }
        qEnd = Math.min(limit, qEnd + 4);
        int replyLen = Math.max(12, qEnd - dnsOff);
        byte[] r = new byte[replyLen];
        System.arraycopy(pkt, dnsOff, r, 0, replyLen);
        r[2] = (byte) 0x85; // QR=1, AA=1, RD=1
        r[3] = (byte) 0x83; // RA=1, RCODE=3 (NXDOMAIN)
        r[6] = 0; r[7] = 0;
        r[8] = 0; r[9] = 0;
        r[10] = 0; r[11] = 0;
        return r;
    }

    static byte[] wrapIpv4Udp(byte[] srcIp, byte[] dstIp, int srcPort, int dstPort, byte[] payload) {
        int udpLen = 8 + payload.length;
        int totalLen = 20 + udpLen;
        byte[] p = new byte[totalLen];
        p[0] = 0x45;
        p[1] = 0x00;
        p[2] = (byte) ((totalLen >> 8) & 0xFF);
        p[3] = (byte) (totalLen & 0xFF);
        p[6] = 0x40;
        p[8] = 64;
        p[9] = 17;
        System.arraycopy(srcIp, 0, p, 12, 4);
        System.arraycopy(dstIp, 0, p, 16, 4);

        int sum = 0;
        for (int i = 0; i < 20; i += 2) {
            sum += ((p[i] & 0xFF) << 8) | (p[i + 1] & 0xFF);
        }
        while ((sum >> 16) != 0) {
            sum = (sum & 0xFFFF) + (sum >> 16);
        }
        int csum = (~sum) & 0xFFFF;
        p[10] = (byte) ((csum >> 8) & 0xFF);
        p[11] = (byte) (csum & 0xFF);

        p[20] = (byte) ((srcPort >> 8) & 0xFF);
        p[21] = (byte) (srcPort & 0xFF);
        p[22] = (byte) ((dstPort >> 8) & 0xFF);
        p[23] = (byte) (dstPort & 0xFF);
        p[24] = (byte) ((udpLen >> 8) & 0xFF);
        p[25] = (byte) (udpLen & 0xFF);
        System.arraycopy(payload, 0, p, 28, payload.length);
        return p;
    }
}
