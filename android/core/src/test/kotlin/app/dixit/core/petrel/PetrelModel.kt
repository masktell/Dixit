package app.dixit.core.petrel

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Lit `petrel.glb` : place des os au repos et points des maillages, pour vérifier les mouvements sur le vrai modèle. */
class PetrelModel private constructor(private val json: JsonObject, private val data: ByteBuffer) {
    private val nodes = json.getValue("nodes").jsonArray.map { it.jsonObject }
    private val names = nodes.map { it.getValue("name").jsonPrimitive.content }
    private val parents = nodes.flatMapIndexed { i, node -> node["children"]?.jsonArray.orEmpty().map { it.jsonPrimitive.int to i } }.toMap()
    private val skin = json.getValue("skins").jsonArray[0].jsonObject
    private val jointNodes = skin.getValue("joints").jsonArray.map { it.jsonPrimitive.int }
    private val inverse = floats(skin.getValue("inverseBindMatrices").jsonPrimitive.int, 16)
    val joints = jointNodes.map(names::get)
    val rest = names.indices.associate { names[it] to local(nodes[it]) }

    fun world(name: String, rig: PetrelRig? = null): FloatArray {
        var node: Int? = names.indexOf(name)
        var matrix = identity()
        while (node != null) {
            matrix = times(rig?.bones?.get(names[node]) ?: rest.getValue(names[node]), matrix)
            node = parents[node]
        }
        return matrix
    }

    /** Points d'un maillage, déplacés par les os. */
    fun points(mesh: String, rig: PetrelRig): List<FloatArray> {
        val index = nodes[names.indexOf(mesh)].getValue("mesh").jsonPrimitive.int
        val attributes = json.getValue("meshes").jsonArray[index].jsonObject.getValue("primitives").jsonArray[0].jsonObject.getValue("attributes").jsonObject
        fun of(name: String) = attributes.getValue(name).jsonPrimitive.int
        val positions = floats(of("POSITION"), 3)
        val joint = offset(of("JOINTS_0"))
        val weight = offset(of("WEIGHTS_0"))
        val bones = joints.mapIndexed { i, name -> times(world(name, rig), inverse.copyOfRange(16 * i, 16 * i + 16)) }
        return List(positions.size / 3) { n ->
            FloatArray(3).also { result ->
                for (k in 0..3) {
                    val m = bones[data.get(joint + 4 * n + k).toInt() and 255]
                    val w = (data.get(weight + 4 * n + k).toInt() and 255) / 255f
                    for (i in 0..2) result[i] += w * (m[i] * positions[3 * n] + m[4 + i] * positions[3 * n + 1] + m[8 + i] * positions[3 * n + 2] + m[12 + i])
                }
            }
        }
    }

    private fun accessor(index: Int) = json.getValue("accessors").jsonArray[index].jsonObject

    private fun offset(index: Int): Int {
        val view = accessor(index).getValue("bufferView").jsonPrimitive.int
        return json.getValue("bufferViews").jsonArray[view].jsonObject.getValue("byteOffset").jsonPrimitive.int
    }

    private fun floats(index: Int, size: Int): FloatArray {
        val start = offset(index)
        return FloatArray(accessor(index).getValue("count").jsonPrimitive.int * size) { data.getFloat(start + 4 * it) }
    }

    private fun local(node: JsonObject): FloatArray {
        val p = node["translation"]?.jsonArray?.map { it.jsonPrimitive.float } ?: listOf(0f, 0f, 0f)
        val (x, y, z, w) = node["rotation"]?.jsonArray?.map { it.jsonPrimitive.float } ?: listOf(0f, 0f, 0f, 1f)
        return floatArrayOf(
            1 - 2 * (y * y + z * z), 2 * (x * y + z * w), 2 * (x * z - y * w), 0f,
            2 * (x * y - z * w), 1 - 2 * (x * x + z * z), 2 * (y * z + x * w), 0f,
            2 * (x * z + y * w), 2 * (y * z - x * w), 1 - 2 * (x * x + y * y), 0f,
            p[0], p[1], p[2], 1f,
        )
    }

    companion object {
        fun read(): PetrelModel {
            val file = ByteBuffer.wrap(File("../app/src/main/assets/petrel.glb").readBytes()).order(ByteOrder.LITTLE_ENDIAN)
            val length = file.getInt(12)
            val text = String(file.array(), 20, length, Charsets.UTF_8)
            file.position(28 + length)
            return PetrelModel(Json.parseToJsonElement(text).jsonObject, file.slice().order(ByteOrder.LITTLE_ENDIAN))
        }

        private fun identity() = FloatArray(16) { if (it % 5 == 0) 1f else 0f }

        private fun times(a: FloatArray, b: FloatArray) = FloatArray(16) { i ->
            val row = i % 4
            val column = i - row
            a[row] * b[column] + a[4 + row] * b[column + 1] + a[8 + row] * b[column + 2] + a[12 + row] * b[column + 3]
        }
    }
}
