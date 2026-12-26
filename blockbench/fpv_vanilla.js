(function () {
    let fpvCameraActive = false;
    let savedCameraState = null;

    let actionCreateRig;
    let actionImportItem;
    let actionToggleCamera;
    let actionExportGLSL;
    let fpvMenu;

    function createFPVRig() {
        Undo.initEdit({ outliner: true, elements: [] });

        // 1. Camera point at origin (0, 0, 0) looking down -Z
        const camGroup = new Group({ name: 'fpv_camera', origin: [0, 0, 0] }).init();
        if (typeof Locator !== 'undefined') {
            new Locator({ name: 'camera_point', position: [0, 0, 0] }).addTo(camGroup).init();
        }

        // 2. Left Arm (4x12x4) pointing forward (-Z)
        const leftArmGroup = new Group({
            name: 'left_arm',
            origin: [-6, -6, -4],
            rotation: [90, 0, 0]
        }).init();
        new Cube({
            name: 'left_arm_mesh',
            from: [-8, -18, -6],
            to: [-4, -6, -2],
            origin: [-6, -6, -4],
            uv_offset: [32, 48]
        }).addTo(leftArmGroup).init();

        // 3. Right Arm (4x12x4) pointing forward (-Z)
        const rightArmGroup = new Group({
            name: 'right_arm',
            origin: [6, -6, -4],
            rotation: [90, 0, 0]
        }).init();
        new Cube({
            name: 'right_arm_mesh',
            from: [4, -18, -6],
            to: [8, -6, -2],
            origin: [6, -6, -4],
            uv_offset: [40, 16]
        }).addTo(rightArmGroup).init();

        // 4. Independent Item Anchor (top-level so weapons can be animated independently and hands posed to match)
        new Group({
            name: 'item_anchor',
            origin: [6, -6, -14]
        }).init();

        Undo.finishEdit('Create FPVvanilla Rig');
        Canvas.updateAll();
        Blockbench.showQuickMessage('FPVvanilla Rig created! Press Shift+F for FPV Camera.');
    }

    function importItemIntoRig() {
        const anchor = Group.all.find(g => g.name === 'item_anchor')
            || Group.all.find(g => g.name === 'right_arm');

        Blockbench.import({
            resource_id: 'fpv_item_import',
            extensions: ['json', 'bbmodel'],
            type: 'Minecraft Model / Blockbench Model',
            readtype: 'text'
        }, function (files) {
            if (!files || !files.length) return;
            const file = files[0];
            try {
                const data = JSON.parse(file.content);
                Undo.initEdit({ outliner: true, elements: [] });

                const itemGroup = new Group({
                    name: file.name.replace(/\.(json|bbmodel)$/i, ''),
                    origin: anchor ? anchor.origin.slice() : [6, -15, -8]
                }).addTo(anchor || 'root').init();

                if (Array.isArray(data.textures)) {
                    data.textures.forEach(tex => {
                        if (tex.source && typeof Texture !== 'undefined') {
                            new Texture({ name: tex.name || 'item_tex' }).fromDataURL(tex.source).add(false);
                        }
                    });
                }

                const elements = data.elements || [];
                elements.forEach((el, idx) => {
                    if (!el.from || !el.to) return;
                    // Center Java item model (0..16 -> -8..8) around item_anchor
                    const offset = anchor ? anchor.origin : [6, -15, -8];
                    const from = [
                        el.from[0] - 8 + offset[0],
                        el.from[1] - 8 + offset[1],
                        el.from[2] - 8 + offset[2]
                    ];
                    const to = [
                        el.to[0] - 8 + offset[0],
                        el.to[1] - 8 + offset[1],
                        el.to[2] - 8 + offset[2]
                    ];
                    new Cube({
                        name: el.name || ('item_part_' + idx),
                        from: from,
                        to: to,
                        origin: offset.slice()
                    }).addTo(itemGroup).init();
                });

                Undo.finishEdit('Import FPV Item');
                Canvas.updateAll();
                Blockbench.showQuickMessage('Imported ' + file.name + ' into item_anchor!');
            } catch (e) {
                Blockbench.showMessageBox({
                    title: 'Import Error',
                    message: 'Failed to parse model JSON: ' + e.message
                });
            }
        });
    }

    function toggleFPVCamera() {
        const preview = Preview.selected;
        if (!preview) return;

        if (!fpvCameraActive) {
            savedCameraState = {
                position: preview.camera.position.toArray(),
                target: preview.controls.target.toArray(),
                fov: preview.camPers ? preview.camPers.fov : 45
            };

            const camLocator = (typeof Locator !== 'undefined')
                ? Locator.all.find(l => l.name === 'camera_point')
                : null;
            const camPos = camLocator ? camLocator.position : [0, 0, 0];

            preview.setProjectionMode(false); // Perspective
            if (preview.setFOV) {
                preview.setFOV(70);
            } else if (preview.camPers) {
                preview.camPers.fov = 70;
                preview.camPers.updateProjectionMatrix();
            }
            preview.camera.position.set(camPos[0], camPos[1], camPos[2]);
            preview.controls.target.set(camPos[0], camPos[1], camPos[2] - 16);
            preview.controls.update();

            fpvCameraActive = true;
            Blockbench.showQuickMessage('FPV Camera Mode: ON (70° FOV)');
        } else {
            if (savedCameraState) {
                if (preview.setFOV) {
                    preview.setFOV(savedCameraState.fov);
                } else if (preview.camPers) {
                    preview.camPers.fov = savedCameraState.fov;
                    preview.camPers.updateProjectionMatrix();
                }
                preview.camera.position.fromArray(savedCameraState.position);
                preview.controls.target.fromArray(savedCameraState.target);
                preview.controls.update();
            }
            fpvCameraActive = false;
            Blockbench.showQuickMessage('FPV Camera Mode: OFF');
        }
    }

    function exportFpvMc() {
        try {
        const anims = Animation.all || [];
        if (typeof Format !== 'undefined' && Format.euler_order && Format.euler_order !== 'ZYX') throw new Error('The shader requires ZYX Euler rotation order.');
        if (!anims.length) throw new Error('Add an idle animation (length 0 is allowed) before exporting.');
        // Server transport holds 96 custom animations across the whole pack; each model may use up to that many.
        if (anims.length > 96) throw new Error('The shader transport supports at most 96 animations in total.');
        const itemGroup = ['group', 'item', 'item_anchor'].map(name => Group.all.find(g => g.name === name)).find(Boolean);
        if (!itemGroup) throw new Error('Missing weapon group: group / item / item_anchor');
        if (itemGroup.parent && itemGroup.parent !== 'root' && itemGroup.parent.name !== 'right_arm') {
            throw new Error('Weapon group must be top-level or directly inside right_arm.');
        }
        if (new Set(Group.all.map(g => g.name)).size !== Group.all.length) throw new Error('Group names must be unique.');

        // A rig arm exists only when its group still owns at least one visible cube.
        // Deleting the arm cube (or the whole group) in Blockbench must hide that arm in game,
        // even if an empty group or stale animator named left_arm remains.
        const leftArmGroup = Group.all.find(g => g.name === 'left_arm') || null;
        const rightArmGroup = Group.all.find(g => g.name === 'right_arm') || null;
        const hasVisibleCube = group => !!group && Cube.all.some(c => c.parent === group && c.visibility !== false);
        const hasLeftArm = hasVisibleCube(leftArmGroup);
        const hasRightArm = hasVisibleCube(rightArmGroup);
        const isArmCube = c => (leftArmGroup && c.parent === leftArmGroup)
            || (rightArmGroup && c.parent === rightArmGroup)
            || c.name === 'left_arm_mesh' || c.name === 'right_arm_mesh';

        const camLocator = (typeof Locator !== 'undefined')
            ? Locator.all.find(l => l.name === 'camera_point')
            : null;
        const camPos = camLocator ? camLocator.position : [0, 0, 0];

        if (camPos.some(v => v !== 0)) throw new Error('Nonzero camera_point is not supported by the shader.');

        function bakeChannel(anim, animator, channel) {
            const keys = animator.keyframes.filter(k => k.channel === channel).sort((a, b) => a.time - b.time);
            if (!keys.length) return [];
            for (const key of keys) {
                if (!Number.isFinite(key.time) || key.time < 0 || key.time > anim.length) throw new Error('Keyframe outside animation length');
                if (key.interpolation === 'step' || key.data_points.length !== 1) throw new Error('Step and pre/post keyframes are not supported yet.');
                for (const axis of ['x', 'y', 'z']) {
                    const value = key.data_points[0][axis];
                    if (value === '' || !Number.isFinite(Number(value))) throw new Error('Molang/non-numeric keyframes are not supported.');
                }
            }
            if (typeof animator.interpolate !== 'function') throw new Error('This Blockbench version has no native animation evaluator.');
            const times = new Set([0, anim.length, ...keys.map(k => k.time)]);
            for (let i = 1; i < Math.ceil(anim.length * 120); i++) times.add(i / 120);
            const savedTime = Timeline.time;
            const savedContext = Animator.MolangParser.context.animation;
            const savedValues = Animator._last_values;
            try {
                Animator.MolangParser.context.animation = anim;
                Animator._last_values = {};
                return [...times].sort((a, b) => a - b).map(t => {
                    Timeline.time = t;
                    const v = animator.interpolate(channel);
                    if (!Array.isArray(v) || v.length !== 3 || v.some(n => !Number.isFinite(n))) throw new Error('Invalid sampled animation value');
                    return { t, x: v[0], y: v[1], z: v[2] };
                });
            } finally {
                Timeline.time = savedTime;
                Animator.MolangParser.context.animation = savedContext;
                Animator._last_values = savedValues;
            }
        }

        const exportedAnims = anims.map(anim => {
            if (!Number.isFinite(anim.length) || anim.length < 0 || anim.length > 1.2) throw new Error('Animation length must be 0..1.2 seconds.');
            if (anim.loop === 'hold') throw new Error('Hold animations are not supported yet.');
            const tracks = {};
            Object.values(anim.animators || {}).forEach(animator => {
                if (!animator || !animator.keyframes || !animator.keyframes.length) return;
                const boneName = animator.name || (animator.group && animator.group.name);
                if (!boneName) return;
                // A deleted left arm cannot be rendered; drop its stale animator instead of failing export.
                if (boneName === 'left_arm' && !hasLeftArm) return;
                if (!['right_arm', 'left_arm', itemGroup.name].includes(boneName)) throw new Error('Unsupported animated group: ' + boneName);
                if (animator.rotation_global || animator.keyframes.some(k => !['position', 'rotation'].includes(k.channel))) throw new Error('Global rotation / scale / effects are not supported.');
                const pos = bakeChannel(anim, animator, 'position');
                const rot = bakeChannel(anim, animator, 'rotation');

                if (pos.length || rot.length) {
                    tracks[boneName] = { position: pos, rotation: rot };
                }
            });

            return {
                name: anim.name,
                length: anim.length,
                loop: anim.loop === 'loop',
                tracks: tracks
            };
        });

        const projectName = (Project && Project.name ? Project.name : 'custom_fpv').replace(/[^a-zA-Z0-9_-]/g, '_');

        // Embed textures as base64 PNG (use getDataURL() so painted/file textures are always captured)
        const textures = (Texture.all || []).map(tex => {
            const url = (typeof tex.getDataURL === 'function') ? tex.getDataURL() : (typeof tex.source === 'string' ? tex.source : '');
            return {
                name: (tex.name || 'texture').replace(/\.png$/i, '').replace(/[^a-zA-Z0-9_-]/g, '_').toLowerCase(),
                data_url: url || ''
            };
        }).filter(t => t.data_url.startsWith('data:image/'));
        if (textures.length !== Texture.all.length) throw new Error('A texture has no embedded image data.');

        // Center around the item group's pivot/origin (so rotations happen around the hilt/grip, not blade center)
        // Exclude arm cubes by group ownership (and legacy mesh names), so a renamed arm mesh is never exported as a weapon.
        const nonArmCubes = Cube.all.filter(c => !isArmCube(c) && c.visibility !== false);
        if (!nonArmCubes.length) throw new Error('No visible weapon cubes found inside the selected weapon group.');
        if (nonArmCubes.some(c => c.parent !== itemGroup)) throw new Error('All weapon cubes must be directly inside the selected weapon group.');
        if (Texture.all.length > 1) throw new Error('Multiple textures are not supported yet; use one texture atlas.');
        let cx = 0, cy = 0, cz = 0;
        if (itemGroup && Array.isArray(itemGroup.origin)) {
            cx = itemGroup.origin[0] || 0;
            cy = itemGroup.origin[1] || 0;
            cz = itemGroup.origin[2] || 0;
        } else if (nonArmCubes.length > 0) {
            let minX = Infinity, minY = Infinity, minZ = Infinity;
            let maxX = -Infinity, maxY = -Infinity, maxZ = -Infinity;
            nonArmCubes.forEach(c => {
                minX = Math.min(minX, c.from[0], c.to[0]); maxX = Math.max(maxX, c.from[0], c.to[0]);
                minY = Math.min(minY, c.from[1], c.to[1]); maxY = Math.max(maxY, c.from[1], c.to[1]);
                minZ = Math.min(minZ, c.from[2], c.to[2]); maxZ = Math.max(maxZ, c.from[2], c.to[2]);
            });
            cx = (minX + maxX) * 0.5;
            cy = (minY + maxY) * 0.5;
            cz = (minZ + maxZ) * 0.5;
        }
        const firstTex = (Texture.all && Texture.all.length > 0) ? Texture.all[0] : null;
        const tw = (firstTex && firstTex.width) ? firstTex.width : ((Project && Project.texture_width) ? Project.texture_width : 16);
        const th = (firstTex && firstTex.height) ? firstTex.height : ((Project && Project.texture_height) ? Project.texture_height : 16);

        // Compute uniform scale around [8, 8, 8] if any cube exceeds Minecraft's [-16, 32] JSON bounds
        let fitScale = 1.0;
        nonArmCubes.forEach(c => {
            [c.from[0] - cx, c.to[0] - cx, c.from[1] - cy, c.to[1] - cy, c.from[2] - cz, c.to[2] - cz].forEach(d => {
                if (d > 24.0) fitScale = Math.min(fitScale, 23.9 / d);
                if (d < -24.0) fitScale = Math.min(fitScale, -23.9 / d);
            });
        });

        const itemCubes = [];
        nonArmCubes.forEach(cube => {
            const cleanFaces = {};
            Object.keys(cube.faces || {}).forEach(dir => {
                const f = cube.faces[dir];
                if (!f || f.texture === null) return;
                const rawUv = Array.isArray(f.uv) ? f.uv : [0, 0, tw, th];
                cleanFaces[dir] = {
                    uv: [
                        +(rawUv[0] * 16 / tw).toFixed(4),
                        +(rawUv[1] * 16 / th).toFixed(4),
                        +(rawUv[2] * 16 / tw).toFixed(4),
                        +(rawUv[3] * 16 / th).toFixed(4)
                    ],
                    texture: '#0'
                };
                if (f.rotation) cleanFaces[dir].rotation = f.rotation;
            });
            const el = {
                from: [(cube.from[0] - cx) * fitScale + 8, (cube.from[1] - cy) * fitScale + 8, (cube.from[2] - cz) * fitScale + 8],
                to:   [(cube.to[0] - cx) * fitScale + 8,   (cube.to[1] - cy) * fitScale + 8,   (cube.to[2] - cz) * fitScale + 8],
                faces: cleanFaces
            };
            if (Array.isArray(cube.rotation)) {
                const rx = cube.rotation[0] || 0;
                const ry = cube.rotation[1] || 0;
                const rz = cube.rotation[2] || 0;
                const ax = Math.abs(rx), ay = Math.abs(ry), az = Math.abs(rz);
                const maxA = Math.max(ax, ay, az);
                if (maxA > 0.01) {
                    if ([ax, ay, az].filter(a => a > 0.01).length !== 1 || ![0, 22.5, 45].some(a => Math.abs(a - maxA) < 0.001)) {
                        throw new Error('Cube rotation must use one axis and 0 / +/-22.5 / +/-45 degrees: ' + cube.name);
                    }
                    const axis = (maxA === ax) ? 'x' : ((maxA === ay) ? 'y' : 'z');
                    const angle = (axis === 'x') ? rx : ((axis === 'y') ? ry : rz);
                    const orig = Array.isArray(cube.origin) ? cube.origin : [cx, cy, cz];
                    el.rotation = {
                        origin: [(orig[0] - cx) * fitScale + 8, (orig[1] - cy) * fitScale + 8, (orig[2] - cz) * fitScale + 8],
                        axis: axis,
                        angle: angle
                    };
                }
            }
            itemCubes.push(el);
        });

        const groupsMeta = (Group.all || []).map(g => ({
            name: g.name,
            parent: (g.parent && g.parent !== 'root' && g.parent.name) ? g.parent.name : null,
            origin: Array.isArray(g.origin) ? g.origin.slice(0, 3) : [0, 0, 0],
            rotation: Array.isArray(g.rotation) ? g.rotation.slice(0, 3) : [0, 0, 0]
        }));

        const payload = {
            format_version: 4,
            name: projectName,
            camera: camPos.slice(0, 3),
            groups: groupsMeta,
            arms: { left: hasLeftArm, right: hasRightArm },
            textures: textures,
            item_model: { group: itemGroup.name, origin: [cx, cy, cz], elements: itemCubes, fit_scale: fitScale },
            animations: exportedAnims
        };

        Blockbench.export({
            resource_id: 'fpvmc_export',
            type: 'FPVvanilla Model & Animation (.fpvmc)',
            extensions: ['fpvmc'],
            name: projectName,
            content: JSON.stringify(payload, null, 2)
        });
        Blockbench.showQuickMessage('Exported ' + projectName + '.fpvmc!');
        } catch (err) {
            Blockbench.showMessageBox({
                title: 'FPVvanilla Export Error',
                message: (err && (err.stack || err.message)) || String(err)
            });
        }
    }

    Plugin.register('fpv_vanilla', {
        title: 'FPVvanilla Studio',
        author: 'FPVvanilla',
        description: 'Author First-Person View arms, import custom items, preview with 70° FPV Camera hotkey (Shift+F), and export GLSL animations for Minecraft 26.3.',
        icon: 'pan_tool',
        version: '1.0.0',
        variant: 'both',

        onload() {
            actionCreateRig = new Action('fpv_create_rig', {
                name: 'Create FPV Arm Rig',
                description: 'Create left_arm, right_arm, item_anchor, and fpv_camera point',
                icon: 'pan_tool',
                click: createFPVRig
            });

            actionImportItem = new Action('fpv_import_item', {
                name: 'Import Item into Rig',
                description: 'Import a sword or custom item model (.json / .bbmodel) into item_anchor',
                icon: 'add_box',
                click: importItemIntoRig
            });

            actionToggleCamera = new Action('fpv_toggle_camera', {
                name: 'Toggle FPV Camera Mode (70°)',
                description: 'Snap viewport to fpv_camera at 70° FOV',
                icon: 'videocam',
                keybind: new Keybind({ key: 'f', shift: true }),
                click: toggleFPVCamera
            });

            actionExportGLSL = new Action('fpv_export_glsl', {
                name: 'Export .fpvmc Package',
                description: 'Export FPV rig & multi-keyframe animations to a .fpvmc file for the Paper server',
                icon: 'archive',
                click: exportFpvMc
            });

            fpvMenu = new BarMenu('fpv_vanilla_menu', [
                'fpv_create_rig',
                'fpv_import_item',
                '_',
                'fpv_toggle_camera',
                '_',
                'fpv_export_glsl'
            ], {
                name: 'FPVvanilla'
            });
            MenuBar.addAction(actionToggleCamera, 'view');
        },

        onunload() {
            if (actionCreateRig) actionCreateRig.delete();
            if (actionImportItem) actionImportItem.delete();
            if (actionToggleCamera) actionToggleCamera.delete();
            if (actionExportGLSL) actionExportGLSL.delete();
            if (fpvMenu) fpvMenu.delete();
        }
    });
})();
