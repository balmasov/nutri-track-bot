package com.nutritrack.bot.appapi;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * The address a request is rate limited by. The application port is only reachable through a reverse
 * proxy on the same machine or Docker network (Caddy), which appends the real client to
 * {@code X-Forwarded-For}; that header is believed only when the connection itself comes from a
 * loopback or private address, so a client cannot choose its own bucket by sending the header.
 * <p>
 * The address is used as a map key in memory and nowhere else.
 */
public final class ClientIp {

    private static final Pattern IPV4 = Pattern.compile("(\\d{1,3}\\.){3}\\d{1,3}");
    /** Hex groups and colons, optionally ending in an embedded IPv4 address; never a host name. */
    private static final Pattern IPV6 = Pattern.compile("(?=.*:)[0-9a-fA-F:]+((\\d{1,3}\\.){3}\\d{1,3})?");

    private ClientIp() {
    }

    /**
     * @param remoteAddr    the peer address of the connection
     * @param forwardedFor  the {@code X-Forwarded-For} header, or null
     * @return the client address: the right-most forwarded address when the peer is a local proxy,
     * otherwise the peer itself
     */
    public static String resolve(String remoteAddr, String forwardedFor) {
        if (forwardedFor != null && isLocalProxy(remoteAddr)) {
            String[] hops = forwardedFor.split(",");
            String last = hops[hops.length - 1].strip();
            if (isLiteral(last)) {
                return last;
            }
        }
        return remoteAddr == null ? "unknown" : remoteAddr;
    }

    /**
     * The rate-limit key of an address: an IPv4 address as it is, an IPv6 address by its /64 network
     * (one device usually has a whole /64 and changes addresses inside it).
     */
    public static String key(String address) {
        InetAddress parsed = parse(address);
        if (parsed instanceof Inet6Address) {
            return HexFormat.of().formatHex(parsed.getAddress(), 0, 8) + "/64";
        }
        return parsed == null ? String.valueOf(address) : parsed.getHostAddress();
    }

    static boolean isLocalProxy(String remoteAddr) {
        InetAddress address = parse(remoteAddr);
        if (address == null) {
            return false;
        }
        if (address.isLoopbackAddress() || address.isSiteLocalAddress() || address.isLinkLocalAddress()) {
            return true;
        }
        // IPv6 unique local addresses fc00::/7 (Docker networks with IPv6)
        return address instanceof Inet6Address && (address.getAddress()[0] & 0xfe) == 0xfc;
    }

    private static boolean isLiteral(String value) {
        if (value == null) {
            return false;
        }
        if (IPV4.matcher(value).matches()) {
            return octetsInRange(value);
        }
        if (!IPV6.matcher(value).matches()) {
            return false;
        }
        int embeddedIpv4 = value.lastIndexOf(':') + 1;
        return !value.substring(embeddedIpv4).contains(".") || octetsInRange(value.substring(embeddedIpv4));
    }

    /** "999.1.1.1" looks like an address but is not one: Java would then look it up as a host name. */
    private static boolean octetsInRange(String dotted) {
        for (String octet : dotted.split("\\.")) {
            if (Integer.parseInt(octet) > 255) {
                return false;
            }
        }
        return true;
    }

    /** Parses an IP literal without ever asking DNS; null when it is not one. */
    private static InetAddress parse(String value) {
        if (!isLiteral(value)) {
            return null;
        }
        try {
            return InetAddress.getByName(value);
        } catch (UnknownHostException e) {
            return null;
        }
    }
}
