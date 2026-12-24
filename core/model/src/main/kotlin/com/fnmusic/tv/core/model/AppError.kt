package com.fnmusic.tv.core.model

sealed interface AppError {
    data object Unauthenticated : AppError
    data object AccountDisabled : AppError
    data object AccessCodeRequired : AppError
    data object InvalidAccessCode : AppError
    data object NetworkUnavailable : AppError
    data object HttpsRequired : AppError
    data class CertificateUntrusted(val host: String? = null) : AppError
    data object HttpRedirect : AppError
    data object NotFound : AppError
    data object UnavailableTrack : AppError
    data object TranscodeUnavailable : AppError
    data object CollectionChanged : AppError
    data object Empty : AppError
    // FNID 连接细分状态：构建期签名 / 查询服务 / 候选地址
    data object FnConnectNotConfigured : AppError
    data class FnIdLookupRejected(val code: Int? = null) : AppError
    data object FnIdLookupUnavailable : AppError
    data object FnIdLookupCertificateUntrusted : AppError
    data class FnIdNoReachableCandidate(val count: Int = 0) : AppError
    data class FnIdCandidateCertificateUntrusted(val count: Int = 0) : AppError
    data class Unknown(val diagnosticCode: String? = null) : AppError
}

class AppException(val error: AppError, cause: Throwable? = null) : Exception(null, cause)
