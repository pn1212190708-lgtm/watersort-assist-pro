package vn.watersort.assist;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.VpnService;
import android.os.ParcelFileDescriptor;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Local zero-root DNS-only AdBlock VpnService scoped exclusively to
 * Sand Sorting Challenge (puzzle.sand.sort.challenge).
 *
 * Routes ONLY DNS packets (10.88.0.2/32) through the TUN interface:
 * - Blocked ad domains -> immediate NXDOMAIN reply (0ms, zero ad load!)
 * - Non-ad domains -> forwarded via protected UDP socket to 1.1.1.1 / 8.8.8.8
 * - All normal game data bypasses the VPN completely (zero latency).
 */
public class AdBlockVpnService extends VpnService {
    static final String ACTION_START = "vn.watersort.assist.VPN_START";
    static final String ACTION_STOP = "vn.watersort.assist.VPN_STOP";
    static final String VPN_ADDR = "10.88.0.1";
    static final String VPN_DNS = "10.88.0.2";

    static volatile boolean active;
    static final AtomicInteger blockedCount = new AtomicInteger(0);

    private ParcelFileDescriptor tun;
    private Thread readerThread;
    private ExecutorService pool;
    private final Object writeLock = new Object();

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_START;
        if (ACTION_STOP.equals(action)) {
            stopVpn();
            stopSelf();
            return START_NOT_STICKY;
        }
        startVpn();
        return START_STICKY;
    }

    private void startVpn() {
        if (tun != null) return;
        Builder b = new Builder();
        b.setSession("WaterSort AdBlock");
        b.addAddress(VPN_ADDR, 32);
        b.addDnsServer(VPN_DNS);
        b.addRoute(VPN_DNS, 32);
        b.setMtu(1500);
        b.setBlocking(true);
        try {
            b.addAllowedApplication(BotService.GAME_PKG);
        } catch (PackageManager.NameNotFoundException ignored) {
            // Game not installed yet; VPN stays DNS-only
        }

        tun = b.establish();
        if (tun == null) {
            active = false;
            return;
        }
        active = true;
        pool = Executors.newCachedThreadPool();
        readerThread = new Thread(this::runLoop, "AdBlockDnsLoop");
        readerThread.start();
    }

    private void stopVpn() {
        active = false;
        if (tun != null) {
            try { tun.close(); } catch (IOException ignored) {}
            tun = null;
        }
        if (readerThread != null) {
            readerThread.interrupt();
            readerThread = null;
        }
        if (pool != null) {
            pool.shutdownNow();
            pool = null;
        }
    }

    private void runLoop() {
        FileInputStream in = new FileInputStream(tun.getFileDescriptor());
        FileOutputStream out = new FileOutputStream(tun.getFileDescriptor());
        byte[] buf = new byte[32767];
        while (active && tun != null) {
            int len;
            try {
                len = in.read(buf);
            } catch (IOException e) {
                break;
            }
            if (len <= 0) continue;
            byte[] pkt = new byte[len];
            System.arraycopy(buf, 0, pkt, 0, len);
            handlePacket(pkt, out);
        }
    }

    private void handlePacket(byte[] pkt, FileOutputStream out) {
        if (pkt.length < 28) return;
        int ver = (pkt[0] >> 4) & 0xF;
        if (ver != 4) return;
        int ihl = (pkt[0] & 0xF) * 4;
        if (ihl < 20 || pkt.length < ihl + 8) return;
        int proto = pkt[9] & 0xFF;
        if (proto != 17) return; // UDP only

        int srcPort = ((pkt[ihl] & 0xFF) << 8) | (pkt[ihl + 1] & 0xFF);
        int dstPort = ((pkt[ihl + 2] & 0xFF) << 8) | (pkt[ihl + 3] & 0xFF);
        if (dstPort != 53) return;

        int dnsOff = ihl + 8;
        int dnsLen = pkt.length - dnsOff;
        if (dnsLen < 12) return;

        String qname = parseDnsQname(pkt, dnsOff, dnsLen);
        if (qname == null) return;

        byte[] srcIp = new byte[4];
        byte[] dstIp = new byte[4];
        System.arraycopy(pkt, 12, srcIp, 0, 4);
        System.arraycopy(pkt, 16, dstIp, 0, 4);

        if (AdDomains.isBlocked(qname)) {
            blockedCount.incrementAndGet();
            byte[] dnsReply = buildNxDomainReply(pkt, dnsOff, dnsLen);
            byte[] ipReply = wrapIpv4Udp(dstIp, srcIp, dstPort, srcPort, dnsReply);
            writePacket(out, ipReply);
            return;
        }

        final byte[] query = new byte[dnsLen];
        System.arraycopy(pkt, dnsOff, query, 0, dnsLen);
        if (pool != null && !pool.isShutdown()) {
            pool.execute(() -> {
                byte[] reply = forwardDns(query);
                if (reply != null) {
                    byte[] ipReply = wrapIpv4Udp(dstIp, srcIp, dstPort, srcPort, reply);
                    writePacket(out, ipReply);
                }
            });
        }
    }

    private void writePacket(FileOutputStream out, byte[] data) {
        synchronized (writeLock) {
            if (!active || tun == null) return;
            try {
                out.write(data);
            } catch (IOException ignored) {
            }
        }
    }

    private byte[] forwardDns(byte[] query) {
        String[] upstreams = {"1.1.1.1", "8.8.8.8"};
        for (String up : upstreams) {
            try (DatagramSocket sock = new DatagramSocket()) {
                if (!protect(sock)) return null;
                sock.setSoTimeout(2500);
                InetAddress addr = InetAddress.getByName(up);
                sock.send(new DatagramPacket(query, query.length, addr, 53));
                byte[] respBuf = new byte[4096];
                DatagramPacket resp = new DatagramPacket(respBuf, respBuf.length);
                sock.receive(resp);
                byte[] out = new byte[resp.getLength()];
                System.arraycopy(respBuf, 0, out, 0, resp.getLength());
                return out;
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    static String parseDnsQname(byte[] data, int offset, int len) {
        int pos = offset + 12;
        int end = offset + len;
        if (pos >= end) return null;
        StringBuilder sb = new StringBuilder();
        while (pos < end) {
            int labelLen = data[pos] & 0xFF;
            if (labelLen == 0) break;
            if ((labelLen & 0xC0) != 0) return null; // compressed pointer not expected in QNAME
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
        // Echo DNS header + first question, with QR=1, AA=1, RA=1, RCODE=3 (NXDOMAIN), ANCOUNT=NSCOUNT=ARCOUNT=0
        int qEnd = dnsOff + 12;
        int limit = dnsOff + dnsLen;
        while (qEnd < limit) {
            int l = pkt[qEnd] & 0xFF;
            qEnd++;
            if (l == 0) break;
            qEnd += l;
        }
        qEnd = Math.min(limit, qEnd + 4); // QTYPE (2) + QCLASS (2)
        int replyLen = Math.max(12, qEnd - dnsOff);
        byte[] r = new byte[replyLen];
        System.arraycopy(pkt, dnsOff, r, 0, replyLen);
        r[2] = (byte) 0x85; // QR=1, AA=1, RD=1
        r[3] = (byte) 0x83; // RA=1, RCODE=3 (NXDOMAIN)
        r[6] = 0; r[7] = 0; // ANCOUNT = 0
        r[8] = 0; r[9] = 0; // NSCOUNT = 0
        r[10] = 0; r[11] = 0; // ARCOUNT = 0
        return r;
    }

    static byte[] wrapIpv4Udp(byte[] srcIp, byte[] dstIp, int srcPort, int dstPort, byte[] payload) {
        int udpLen = 8 + payload.length;
        int totalLen = 20 + udpLen;
        byte[] p = new byte[totalLen];
        p[0] = 0x45; // IPv4, IHL=5 (20 bytes)
        p[1] = 0x00;
        p[2] = (byte) ((totalLen >> 8) & 0xFF);
        p[3] = (byte) (totalLen & 0xFF);
        p[4] = 0; p[5] = 0; // ID
        p[6] = 0x40; p[7] = 0x00; // Don't Fragment
        p[8] = 64; // TTL
        p[9] = 17; // UDP
        // checksum at p[10..11] computed below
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

        // UDP header (checksum 0 = optional in IPv4)
        p[20] = (byte) ((srcPort >> 8) & 0xFF);
        p[21] = (byte) (srcPort & 0xFF);
        p[22] = (byte) ((dstPort >> 8) & 0xFF);
        p[23] = (byte) (dstPort & 0xFF);
        p[24] = (byte) ((udpLen >> 8) & 0xFF);
        p[25] = (byte) (udpLen & 0xFF);
        p[26] = 0; p[27] = 0;

        System.arraycopy(payload, 0, p, 28, payload.length);
        return p;
    }

    @Override
    public void onRevoke() {
        stopVpn();
        super.onRevoke();
    }

    @Override
    public void onDestroy() {
        stopVpn();
        super.onDestroy();
    }
}
