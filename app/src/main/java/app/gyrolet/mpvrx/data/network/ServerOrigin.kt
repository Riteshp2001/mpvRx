// SPDX-License-Identifier: AGPL-3.0-or-later

package app.gyrolet.mpvrx.data.network

import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import java.net.ProtocolException

internal fun HttpUrl.hasSameOrigin(other: HttpUrl): Boolean =
  scheme == other.scheme && host == other.host && port == other.port

internal fun HttpUrl.resolveServerResource(reference: String): HttpUrl? =
  newBuilder()
    .encodedPath("${encodedPath.trimEnd('/')}/")
    .build()
    .resolve(if (reference.startsWith("//")) reference else reference.removePrefix("/"))

/** Custom authentication headers are not automatically stripped on redirects by OkHttp. */
internal fun OkHttpClient.restrictRedirectsToOrigin(): OkHttpClient =
  newBuilder()
    .followSslRedirects(false)
    .addNetworkInterceptor { chain ->
      val request = chain.request()
      if (!request.url.hasSameOrigin(chain.call().request().url)) {
        throw ProtocolException("Cross-origin redirects are not allowed for this request")
      }
      chain.proceed(request)
    }.build()
