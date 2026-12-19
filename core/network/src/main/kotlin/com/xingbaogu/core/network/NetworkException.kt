package com.xingbaogu.core.network

public abstract class NetworkException protected constructor(message: String) : Exception(message) {
    public class Disabled(public val purpose: NetworkPurpose) : NetworkException("$purpose network access is disabled")
    public class Timeout : NetworkException("Network request timed out")
    public class Transport : NetworkException("Network transport failed")
}
