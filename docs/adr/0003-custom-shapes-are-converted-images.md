# Custom shapes are images converted to a density grid

> Status: accepted

## Context

A layer takes its shape from a sealed set of built-in shapes, so a developer can't make the graph form their own logo,
icon or outline. The engine asks a shape one thing, its density at a point, once per cell on every frame that isn't
reused, and compares specs to decide whether a still frame can be.

## Decision

- One more built-in shape, `ShapePrimitive.Mask`, draws a `MorpheusGraphMask`: an immutable grid of densities from 0 to 1
  with the image's proportions. `ShapePrimitive` stays sealed.
- The caller decodes the image and converts it once, outside the frame loop. A density is then a blend of four values,
  and allocates nothing.
- Images are scaled down, averaging pixels, to at most 256 values along the longer side. It is an internal limit.
- An `ImageVector` or a `Path` is drawn once to a bitmap of that size and converted like any image, so there is one way
  from pixels to density. The library walks the vector's tree itself, because Compose's own vector painter is composable
  and a mask should be possible outside a composition. A mask in a top-level value has to be lazy, since the browser loads Skia late.
- A mask's softened rim comes from a second grid, the depth of each value inside the silhouette, computed by an exact
  linear-time distance transform on first need, once per mask and once for its inverse.
- Masks compare by contents, so recreating one leaves a graph as it is.
- Grey is a lower density, so greyscale needs nothing from the engine: fewer nodes, not fainter ones.

## Considered options

- **A density function written by the caller**, behind an open `ShapePrimitive` interface. Rejected: it would run for
  every cell on every frame, where slow or allocating code hurts most, and it couldn't be exported or compared.
- **Reading image files in the library.** Rejected: the library depends only on Compose runtime, UI and animation, and
  the app already has its own decoding and loading.
- **An SVG parser.** Rejected: a project of its own. An SVG converted to an XML vector, or its path data, takes the vector route.

## Consequences

- A mask's detail is bounded by its grid, and what reads on screen by the layer's cell density: strokes and gaps need
  about 2 cells to read, 3 to be clean, at the default `maxEdgeFactor` of 2.2.
