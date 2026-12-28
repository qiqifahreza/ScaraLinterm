"""Render freedesktop icons as a non-root Debian user. Input is base64 data only."""
import base64
import ctypes as c
from pathlib import Path

roots = (Path('/usr/local/share'), Path('/usr/share'))
sizes = ('128x128', '96x96', '256x256', '64x64', '48x48', 'scalable', '512x512', '32x32', '24x24', '16x16')
locations = []
for root in roots:
    theme = root / 'icons/hicolor'
    locations.extend(theme / size / 'apps' for size in sizes)
    locations.append(root / 'pixmaps')
    locations.extend(sorted((root / 'icons').glob('*/*/apps')))
locations = list(dict.fromkeys(path for path in locations if path.is_dir()))

def candidates(name):
    if name.startswith('/'):
        yield Path(name)
        return
    if not name or '/' in name or name in ('.','..'):
        return
    for folder in locations:
        for ext in ('.png', '.svg', '.xpm', '.jpg', '.webp', ''):
            yield folder / (name + ext)
    for size in ('48x48', '32x32', '16x16'):
        yield Path('/usr/share/pixmaps') / (name + '_' + size + '.xpm')

pointer = c.c_void_p
pix = c.CDLL('libgdk_pixbuf-2.0.so.0')
load = pix.gdk_pixbuf_new_from_file_at_scale
load.restype = pointer
save = pix.gdk_pixbuf_save_to_buffer
def render(path):
    image = pointer(load(bytes(path), 112, 112, 1, None))
    if not image and path.suffix.lower() == '.svg':
        svg = c.CDLL('librsvg-2.so.2')
        svg.rsvg_pixbuf_from_file_at_max_size.restype = pointer
        image = pointer(svg.rsvg_pixbuf_from_file_at_max_size(bytes(path), 112, 112, None))
    if not image:
        return
    buf, length = pointer(), c.c_size_t()
    try:
        if save(image, c.byref(buf), c.byref(length), b'png', None, None) and length.value <= 131072:
            return c.string_at(buf, length.value)
    finally:
        pix.g_free(buf)
        pix.g_object_unref(image)

def icons(encoded):
    for i, token in enumerate(encoded.split()):
        name = base64.b64decode(token).decode()
        for path in candidates(name):
            try:
                if not path.is_file() or path.stat().st_size > 4194304:
                    continue
                data = render(path)
                if data:
                    print(i, base64.b64encode(data).decode(), flush=True)
                    break
            except (OSError, ValueError, AttributeError):
                continue
