<p align="center">
  <a href="https://rmakowiecki.github.io/Morpheus/">
    <img src="docs/assets/hero.webp" width="540" alt="A graph shaped like two pills morphing into two crossing ribbons and back">
  </a>
</p>

# Morpheus

**An animated graph for Compose that morphs from one shape to another.** One modifier puts a living graph of
nodes and edges behind your content; change its spec and it reshapes in place, with comets carrying the light
across.

[**Live demo**](https://rmakowiecki.github.io/Morpheus/) · runs in your browser, no install

> **Viewer discretion is advised.** Some samples have bright, fast-moving lights and rapid changes in brightness,
> which can trigger seizures in people with photosensitive epilepsy.

- **Morphs.** A graph turns into another one without a cut. Layers of one morph family keep every node in place
  and only reshape and recolor; other layers dissolve.
- **Shapes.** Pills, ribbons, blooms, rings, rects, triangles and [your own images and vectors](#a-shape-of-your-own),
  alone or combined, on as many layers as you like.
- **Fills.** Solid, linear and radial fills that blend through a morph, or any `Brush`, shaders included.
- **Comets.** Bright heads carry light from the old shape to the new one while a morph runs. They matter most when
  the old and new shapes don't overlap: the comets carry the light from the nodes that leave to the nodes that arrive,
  as if moving the graph across.
- **Compose only.** `:morpheus` depends on the Compose runtime, UI and animation, nothing else.

## Quick start

Nothing is on Maven Central yet, so add this repository as a git submodule, pin it to a
[release](https://github.com/rmakowiecki/Morpheus/releases) and include it as a composite build:

```shell
git submodule add https://github.com/rmakowiecki/morpheus.git morpheus
git -C morpheus checkout v0.1.0
```

A submodule follows the default branch, `develop`, unless you pin it. `main` holds the released commits only, and
the live demo is built from `develop`, so it can show changes no release has yet.

```kotlin
// settings.gradle.kts
includeBuild("morpheus")
```

```kotlin
// a module's build.gradle.kts
implementation("com.rossomak:morpheus")
```

Gradle substitutes the coordinates with the included project. Once the modules are published, drop the
`includeBuild` line and the submodule, and add a version. Keep your build on the Kotlin, AGP and Compose
Multiplatform versions in [`gradle/libs.versions.toml`](gradle/libs.versions.toml), so the composite build
resolves one of each.

**Platforms:** Android 8.0+ (API 26), desktop JVM, and the browser (wasm, needs a browser with WebAssembly GC).
There is no iOS target yet.

### A graph behind your content

```kotlin
@Composable
fun QuickStartSample(modifier: Modifier = Modifier, spec: MorpheusGraphSpec = MorpheusGraphPresets.glowConstellation) {
    Box(modifier.fillMaxSize().morpheusGraphBackground(spec))
}
```

### A graph that morphs

Both specs below are in one morph family, so the nodes stay where they are while the shape changes.

```kotlin
var showBloom by remember { mutableStateOf(false) }
val morph = animateMorpheusGraphMorph(
    target = if (showBloom) MorpheusGraphPresets.MorphFamily.cornerBloom else MorpheusGraphPresets.MorphFamily.ribbon,
    animationSpec = tween(2_000),
)
Box(Modifier.fillMaxSize().morpheusGraphBackground(morph))
```

Flip `showBloom` from anywhere, such as a selected tab, and the graph morphs from wherever it is.

A [shape of your own](#a-shape-of-your-own) morphs like any other, so one logo can turn into another. Its outline doesn't
bend: within one morph family, nodes that both shapes show stay, and the others switch off or on.

To find a look of your own, tune any sample in the [live demo](https://rmakowiecki.github.io/Morpheus/), then press
**Copy as Kotlin** in its Tune pane to copy the tuned spec.

### A shape of your own

A mask turns an image or a vector into a shape. Convert it once and keep the mask: converting reads every pixel, and
one mask can serve any number of shapes, layers and specs.

From an image your app has already decoded:

```kotlin
@Composable
fun ImageGraph(image: ImageBitmap, modifier: Modifier = Modifier) {
    val spec = remember(image) {
        val shape = ShapePrimitive.Mask(mask = image.toMorpheusGraphMask(), size = 0.8f)
        MorpheusGraphSpec(seed = 7, layers = listOf(MorpheusGraphLayerSpec(density = 90f, envelopeFloor = 0f, shapes = listOf(shape))))
    }
    Box(modifier.fillMaxSize().morpheusGraphBackground(spec))
}
```

From an `ImageVector`:

```kotlin
@Composable
fun VectorGraph(vector: ImageVector, modifier: Modifier = Modifier) {
    val spec = remember(vector) {
        val shape = ShapePrimitive.Mask(mask = vector.toMorpheusGraphMask(), size = 0.8f)
        MorpheusGraphSpec(seed = 7, layers = listOf(MorpheusGraphLayerSpec(density = 90f, envelopeFloor = 0f, shapes = listOf(shape))))
    }
    Box(modifier.fillMaxSize().morpheusGraphBackground(spec))
}
```

Outside a composable, keep the mask in a `by lazy` value: in the browser a conversion needs Skia, which Compose loads
before its first composition, but after plain top-level values may have been read.

A `Path` converts the same way. An image's and a vector's margins count toward `size`; a path has none, since its frame
is its bounding box.

**What becomes dense.** Where the picture has any transparency, its alpha is the density; otherwise its brightness is,
with white dense. A vector counts as transparent only where it is less than half opaque. Pass a
`MorpheusGraphMaskSource` to choose yourself. Grey, or half-transparent, means fewer nodes, not
fainter ones.

**SVG.** Compose's resource loader
[doesn't read SVG on Android](https://kotlinlang.org/docs/multiplatform/compose-multiplatform-resources-usage.html): it
throws at runtime. Two routes work on every platform:

- Convert the SVG to an XML vector, for example with Android Studio's Vector Asset tool, and load it with
  `vectorResource`, which gives an `ImageVector`.
- For a logo that is one filled path, copy its path data, the `d` attribute, and convert that:
  `PathParser().parsePathString(pathData).toPath().toMorpheusGraphMask()`. If the SVG says `fill-rule="evenodd"`, set the
  path's `fillType` to `PathFillType.EvenOdd` first. Strokes, transforms and several paths need the first route.

**Choosing a readable size.** What reads is measured in cells, and a layer's `density` is the number of cells along the
window's longer side. At the default `maxEdgeFactor` of 2.2, strokes and gaps need at least 2 cells to read, and 3 to be
clean; narrower strokes thin out and break up, and edges bridge narrower gaps.

For example, take a logo whose thinnest stroke and narrowest gap are 1/24 of its longer side, on a graph that fills the
window. For 3 cells across them the whole logo needs 3 × 24 = 72 cells, and it covers `size` × `density` of them: a
`size` of 0.8 with a `density` of 90 gives exactly 72. A smaller logo needs a higher cell density.

## Modules

| Module | Coordinates | What it is |
| --- | --- | --- |
| `:morpheus` | `com.rossomak:morpheus` | The graph: specs, presets, morphs, fills and the one modifier. Depends only on Compose runtime, UI and animation. |
| `:morpheus-tuner` | `com.rossomak:morpheus-tuner` | A Material3 tuning sheet and playground for designing specs, with export to Kotlin source. |
| `:morpheus-playground` | not published | A desktop app hosting the tuner: `./gradlew :morpheus-playground:run`. |
| `samples` | not published | The live demo as a desktop app (`./gradlew :samples:gallery:run`), and the capture tool behind the hero. |

## How it works

- **A spec describes a graph.** A `MorpheusGraphSpec` is a seed, a list of layers and an optional fill that layers
  can override. Each layer describes one mesh, an independent set of nodes and edges, drawn back to front, with its
  own cell density, edge rule, glow, node sizes, motion and shapes.
- **A layer is a pool of potential nodes.** Each layer lays a seeded, pseudo-random grid of cells over the surface.
  Each cell is a potential node, with a fixed home, a small drift around it and a fixed random roll. A cell becomes a
  node of the layer's mesh only while it is active, and at any moment most cells are not.
- **Shapes decide which cells are active.** A shape is a density field, a number from 0 to 1 at every point of the
  surface, saying how crowded with nodes that spot should be. A layer takes the strongest of its shapes at each point. A cell is active when the density at its home passes its
  own roll, so a density of 0.7 fills about 70% of the cells there, always the same ones. Nodes fade in and out rather
  than pop.
- **Activity changes all the time.** These rules run every frame, not once when the spec is built. Beyond density, a
  node is drawn only if it is present enough, and it needs two visible edges or it is repaired or pruned. During
  a morph each cell switches between its state at the old shape and its state at the new one, so the old shape
  recedes and the new one grows as a front.
- **Edges come from a rule.** `EdgeRule.Proximity` joins every pair within reach, `FixedTriangulation` triangulates
  once and keeps the edges while nodes drift, and `LivingDelaunay` re-triangulates every frame, fading edges that
  flip. The triangulation is hand-written, not a dependency.
- **A morph switches presence.** A morph runs per layer. Layers of one morph family share an identical grid, so a
  morph between them reuses the same cells: the nodes stay put, presence and fill interpolate, and comets carry light
  from the nodes that leave to the nodes that arrive. Other layer pairs dissolve instead. A morph can stop, reverse
  and be interrupted part way, and it starts from what is on screen.
- **Comets bridge shapes that don't overlap.** Where the old and new shapes share cells, the nodes in them just stay.
  Where they share none, every node of the old shape fades out and every node of the new one fades in, with nothing
  linking the two. Comets fill that gap: each flies from the nodes only the old shape shows to the nodes only the new
  one shows, lighting the cells it passes, so the light appears to travel across.
- **Drawing is batched.** `Modifier.morpheusGraphBackground` draws every layer back to front with `drawBehind`:
  edges and dots go out in point batches, one native draw call per batch, and the frame loop follows the frame
  clock and pauses below the lifecycle's `STARTED`.

## Project structure

```
morpheus/               the library: specs, presets, engine, morphs, fills and the modifier
  src/commonMain          the engine and API, shared by every target
  src/androidMain         point-batch drawing on Android
  src/skikoMain           point-batch drawing on desktop JVM and the browser
morpheus-tuner/         the tuning sheet and playground, with export to Kotlin source
morpheus-playground/    a desktop app hosting the tuner
samples/
  shared/                 the sample composables and their registry
  gallery/                the live demo, on desktop and in the browser
  capture/                a headless tool that renders samples to WebP and PNG
build-logic/            convention plugins for targets, libraries, samples and static analysis
config/detekt/          detekt configuration
docs/                   the benchmark recipe, design notes, and the README's hero in assets/
scripts/                benchmark runners
.github/workflows/      CI, the release of a merge into main, and the deploy of the live demo to GitHub Pages
```

Guides for each module are coming. Until then:

- [Releases](https://github.com/rmakowiecki/Morpheus/releases) lists what changed.
- [`docs/benchmark.md`](docs/benchmark.md) measures what a frame costs.
- [`CONTEXT.md`](CONTEXT.md) defines the words used here: graph, spec, seed, layer, mesh, cell, node, edge, edge rule, shape, mask, density, fill chance, surface, window, preset, fill, glow, hot node, morph, morph family, presence, dissolve and comet.

## Contributing

[`CONTRIBUTING.md`](CONTRIBUTING.md) has the checks to run before a pull request.

## License

[MIT](LICENSE) © 2026 Radosław Makowiecki
