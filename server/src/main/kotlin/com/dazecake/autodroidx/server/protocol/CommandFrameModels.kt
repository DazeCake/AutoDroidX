package com.dazecake.autodroidx.server.protocol

data class DeviceInfoResponse(
    val protocolVersion: ProtocolVersion,
    val serial: String,
    val exitCode: String,
    val metadata: RuntimeMetadataDto,
)
