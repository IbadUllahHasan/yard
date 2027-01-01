package yard.drone.app.ui

import com.google.android.filament.Box
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndexBuffer
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.Scene
import com.google.android.filament.VertexBuffer

/**
 * Draws many copies of a few small models, each in its own place. The copies share their triangles, so the
 * graphics chip gets those once, and draws all copies of a model in one go where it can.
 */
internal class Crowd(
    private val engine: Engine,
    private val scene: Scene,
    private var material: MaterialInstance,
    private val looks: () -> List<List<WorldFace>>,
    private val isLight: Boolean = false,
    private val buffers: (MeshPart) -> Pair<VertexBuffer, IndexBuffer>,
) {
    private class Model(val part: MeshPart, val vertices: VertexBuffer, val indices: IndexBuffer) {
        val copies = ArrayList<Int>()
        var shown = 0
        var used = 0
    }

    private var models: List<Model> = emptyList()
    private val at = FloatArray(16)

    fun show(poses: List<Pose>) {
        if (models.isEmpty()) {
            if (poses.isEmpty()) return
            models = looks().map { faces ->
                val part = meshOf(faces, castsShadow = !isLight)
                val (vertices, indices) = buffers(part)
                Model(part, vertices, indices)
            }
        }
        for (model in models) model.used = 0
        val transforms = engine.transformManager
        for (pose in poses) {
            val model = models[if (isLight) 0 else pose.model]
            if (model.used == model.copies.size) model.copies += copyOf(model)
            val entity = model.copies[model.used]
            if (model.used == model.shown) {
                scene.addEntity(entity)
                model.shown++
            }
            model.used++
            placePose(pose, at)
            transforms.setTransform(transforms.getInstance(entity), at)
        }
        for (model in models) while (model.shown > model.used) scene.removeEntity(model.copies[--model.shown])
    }

    /** Draws all of them with another material from now on. */
    fun wear(next: MaterialInstance) {
        material = next
        val looks = engine.renderableManager
        for (model in models) for (entity in model.copies) looks.setMaterialInstanceAt(looks.getInstance(entity), 0, next)
    }

    private fun copyOf(model: Model): Int {
        val entity = EntityManager.get().create()
        RenderableManager.Builder(1)
            .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, model.vertices, model.indices)
            .material(0, material)
            .boundingBox(Box(model.part.center, model.part.half))
            .layerMask(0xFF, ScenePainter.LAND_LAYER)
            .castShadows(!isLight)
            .receiveShadows(!isLight)
            .build(engine, entity)
        engine.transformManager.create(entity)
        return entity
    }

    fun destroy() {
        for (model in models) {
            for ((i, entity) in model.copies.withIndex()) {
                if (i < model.shown) scene.removeEntity(entity)
                engine.destroyEntity(entity)
                EntityManager.get().destroy(entity)
            }
            engine.destroyVertexBuffer(model.vertices)
            engine.destroyIndexBuffer(model.indices)
        }
        models = emptyList()
    }
}
