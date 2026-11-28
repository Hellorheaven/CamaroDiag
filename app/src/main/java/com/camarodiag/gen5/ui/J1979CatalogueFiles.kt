package com.camarodiag.gen5.ui

import android.content.ContentResolver
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.MessageDigest

/** User-selected SAF inputs only. Reference is hashed incrementally rather
 * than loaded into Android memory. Every input is reread before publication. */
internal object J1979CatalogueFiles {
    data class Inputs(val catalogue: Uri, val reference: Uri, val report: Uri, val referencePin: String) {
        fun validate() {
            require(listOf(catalogue, reference, report).all { it.scheme == "content" }) {
                "SAF document inputs required"
            }
            require(setOf(catalogue, reference, report).size == 3) { "Distinct input documents required" }
            J1979DocumentedCatalogue.digest(referencePin)
        }
    }
    data class Prepared(val bytes: ByteArray, val result: J1979CatalogueProjection.Result,
                        val candidateSha: String? = null)
    private fun read(resolver: ContentResolver, uri: Uri, max: Int, current: () -> Unit): ByteArray {
        current()
        val input = resolver.openInputStream(uri) ?: throw IOException("Input unavailable")
        input.use { stream ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            var total = 0
            while (true) {
                current()
                val n = stream.read(buffer)
                if (n < 0) break
                if (n == 0) throw IOException("Input made no progress")
                total += n
                require(total <= max) { "Input exceeds byte limit" }
                out.write(buffer, 0, n)
            }
            require(total > 0) { "Empty input" }
            current()
            return out.toByteArray()
        }
    }
    private fun hash(resolver: ContentResolver, uri: Uri, max: Int, current: () -> Unit): String {
        current()
        val input = resolver.openInputStream(uri) ?: throw IOException("Input unavailable")
        input.use { stream ->
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                current()
                val n = stream.read(buffer)
                if (n < 0) break
                if (n == 0) throw IOException("Input made no progress")
                total += n
                require(total <= max.toLong()) { "Input exceeds byte limit" }
                digest.update(buffer, 0, n)
            }
            require(total > 0) { "Empty input" }
            current()
            return J1979DocumentedCatalogue.digestText(digest.digest())
        }
    }
    suspend fun prepare(resolver: ContentResolver, inputs: Inputs, expectedVin: String, current: () -> Unit, csv:Boolean=false): Prepared {
        inputs.validate()
        require(J1979CatalogueProjection.validVin(expectedVin))
        val cat = read(resolver, inputs.catalogue, J1979DocumentedCatalogue.MAX_CATALOGUE_BYTES, current)
        val source = read(resolver, inputs.report, J1979DocumentedCatalogue.MAX_REPORT_BYTES, current)
        val digest = hash(resolver, inputs.reference, J1979DocumentedCatalogue.MAX_REFERENCE_BYTES, current)
        require(digest == inputs.referencePin) { "Reference digest mismatch" }
        current()
        val result = if (source.size >= 3 && source[0] == 67.toByte() && source[1] == 70.toByte() && source[2] == 1.toByte())
            J1979FreezeCatalogue.build(cat, digest, source, expectedVin)
        else J1979CatalogueProjection.build(cat, digest, source, expectedVin)
        val output = if(csv) J1979CatalogueCsv.encode(result) else J1979CatalogueJson.encode(result.document)
        revalidate(resolver, inputs, result, current)
        return Prepared(output, result)
    }
    suspend fun prepareVerification(resolver:ContentResolver, inputs:Inputs, candidate:Uri,
                                    vin:String,current:()->Unit,csv:Boolean=false):Prepared {
        require(candidate.scheme=="content"&&candidate !in setOf(inputs.catalogue,inputs.reference,inputs.report))
        val original=prepare(resolver,inputs,vin,current,csv)
        val saved=read(resolver,candidate,J1979CatalogueVerification.MAX_BYTES,current)
        val proof=J1979CatalogueVerification.verify(original.result,saved,vin,csv)
        val candidateSha=J1979DocumentedCatalogue.sha(saved)
        revalidateVerification(resolver,inputs,candidate,original.result,candidateSha,current)
        return Prepared(proof,original.result,candidateSha)
    }

    fun revalidateVerification(resolver:ContentResolver,inputs:Inputs,candidate:Uri,
                               result:J1979CatalogueProjection.Result,candidateSha:String,current:()->Unit) {
        require(candidate.scheme=="content"&&candidate !in setOf(inputs.catalogue,inputs.reference,inputs.report))
        revalidate(resolver,inputs,result,current)
        require(hash(resolver,candidate,J1979CatalogueVerification.MAX_BYTES,current)==candidateSha) {
            "Saved catalogue projection changed"
        }
        current()
    }

    fun revalidate(resolver: ContentResolver, inputs: Inputs, result: J1979CatalogueProjection.Result,
                   current: () -> Unit) {
        inputs.validate()
        require(hash(resolver, inputs.catalogue, J1979DocumentedCatalogue.MAX_CATALOGUE_BYTES, current) == result.catalogueSha &&
            hash(resolver, inputs.report, J1979DocumentedCatalogue.MAX_REPORT_BYTES, current) == result.reportSha &&
            hash(resolver, inputs.reference, J1979DocumentedCatalogue.MAX_REFERENCE_BYTES, current) == result.referenceSha &&
            inputs.referencePin == result.referenceSha) { "Projection inputs changed" }
        current()
    }
}
