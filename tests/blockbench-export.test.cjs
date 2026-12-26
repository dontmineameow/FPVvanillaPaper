// Run: node tests/blockbench-export.test.cjs [optional-read-only-bbmodel-path]
const fs = require('node:fs');
const vm = require('node:vm');
const assert = require('node:assert/strict');
const path = require('node:path');
const source = fs.readFileSync(path.join(__dirname, '../blockbench/fpv_vanilla.js'), 'utf8');

function fixture() {
    const arm = { name: 'right_arm', origin: [6,-6,-4], rotation: [90,0,0], parent: 'root' };
    const left = { name: 'left_arm', origin: [-6,-6,-4], rotation: [90,0,0], parent: 'root' };
    const group = { name: 'group', origin: [4,-15,-8], rotation: [-90,0,0], parent: arm };
    return { groups: [{name:'item_anchor',origin:[6,-6,-14],parent:'root'}, arm, left, group],
        cubes: [{ name:'blade', parent:group, from:[4,-15,-8], to:[5,-14,-7], rotation:[0,0,0], faces:{} },
                { name:'left_arm_mesh', parent:left, from:[-8,-18,-6], to:[-4,-6,-2], faces:{} },
                { name:'right_arm_mesh', parent:arm, from:[4,-18,-6], to:[8,-6,-2], faces:{} }],
        textures: [], anims: [] };
}
function run(data) {
    let click, payload, error;
    const previousValues = { sentinel: 17 };
    const timeline = { time: 0.123 };
    const animator = { _last_values: previousValues, MolangParser: { context: { animation: 'previous' } } };
    const context = { console, Group:{all:data.groups}, Cube:{all:data.cubes}, Texture:{all:data.textures},
        Project:{name:'test',texture_width:16,texture_height:16}, Animation:{all:data.anims}, Timeline:timeline, Animator:animator,
        Plugin:{register(id,p){p.onload();}},
        Action:function(id,opts){if(id==='fpv_export_glsl')click=opts.click;},
        Keybind:function(){}, BarMenu:function(){}, MenuBar:{addAction(){}},
        Blockbench:{export(opts){payload=JSON.parse(opts.content);},showQuickMessage(){},showMessageBox(opts){error=opts.message;}} };
    vm.createContext(context);
    vm.runInContext(source, context);
    for (const anim of data.anims) for (const track of Object.values(anim.animators || {})) track.testTime = () => timeline.time;
    click();
    assert.equal(timeline.time, 0.123, 'export must restore preview time');
    assert.equal(animator.MolangParser.context.animation, 'previous');
    assert.equal(animator._last_values, previousValues);
    return { payload, error, context };
}

let data = fixture();
// A deliberately nonlinear native-evaluator stub proves the exporter samples the evaluator,
// rather than substituting linear interpolation. This is not a visual Blockbench integration test.
const nativeTrack = {name:'right_arm',keyframes:[{channel:'rotation',time:0,data_points:[{x:0,y:0,z:0}]},
    {channel:'rotation',time:1,data_points:[{x:100,y:0,z:0}]}]};
nativeTrack.interpolate = function() { return [100 * this.testTime() ** 2, 0, 0]; };
data.anims = [{name:'idle',length:1,loop:'loop',animators:{arm:nativeTrack}}];
let result = run(data);
assert.equal(result.error, undefined);
assert.equal(result.payload.format_version,4);
assert.equal(result.payload.item_model.group,'group');
assert.deepEqual(result.payload.item_model.origin,[4,-15,-8]);
assert.deepEqual(result.payload.item_model.elements[0].from,[8,8,8]);
assert.equal(result.payload.animations[0].tracks.right_arm.rotation.length,121);
assert.equal(result.payload.animations[0].tracks.right_arm.rotation[60].x,25);
data.cubes[0].rotation=[22.5,22.5,0];
assert.match(run(data).error,/Cube rotation/);
data=fixture();
data.anims=[{name:'idle',length:0,loop:'loop',animators:{}}];
assert.equal(run(data).error,undefined);
data.anims[0].length=2;
assert.match(run(data).error,/0..1.2/);
data.anims[0].length=0;
data.anims[0].animators={arm:{name:'right_arm',keyframes:[{channel:'scale'}]}};
assert.match(run(data).error,/scale/);
data=fixture();
data.anims=[{name:'idle',length:0,loop:'loop',animators:{}}];
data.textures=[{source:''}];
assert.match(run(data).error,/texture has no embedded/);

// Left arm: own track is exported, and arm presence follows visible cubes in the arm group.
data = fixture();
const leftAnimator = { name:'left_arm', keyframes:[{channel:'rotation',time:0,data_points:[{x:'0',y:'0',z:'0'}]}] };
leftAnimator.interpolate = function() { return [15, 0, 0]; };
data.anims = [{name:'idle',length:0.5,loop:'loop',animators:{left:leftAnimator}}];
result = run(data);
assert.equal(result.error, undefined, result.error);
assert.equal(result.payload.arms.left, true);
assert.equal(result.payload.arms.right, true);
assert.equal(result.payload.animations[0].tracks.left_arm.rotation[0].x, 15);
assert.equal(result.payload.item_model.elements.length, 1, 'arm cubes must never become weapon cubes');

// Hidden or deleted left arm cube: arm reported absent, stale left_arm animator dropped.
data.cubes[1].visibility = false;
result = run(data);
assert.equal(result.error, undefined, result.error);
assert.equal(result.payload.arms.left, false);
assert.equal(result.payload.animations[0].tracks.left_arm, undefined);
data.cubes.splice(1, 1);
result = run(data);
assert.equal(result.error, undefined, result.error);
assert.equal(result.payload.arms.left, false);
assert.equal(result.payload.animations[0].tracks.left_arm, undefined);

// Whole left_arm group removed (deleted hand) with no animators.
data = fixture();
data.groups = data.groups.filter(g => g.name !== 'left_arm');
data.cubes = data.cubes.filter(c => c.name !== 'left_arm_mesh');
data.anims = [{name:'idle',length:0,loop:'loop',animators:{}}];
result = run(data);
assert.equal(result.error, undefined, result.error);
assert.equal(result.payload.arms.left, false);
assert.equal(result.payload.item_model.group, 'group');

// Hidden right arm cube: arm marked absent, weapon group still inherits right_arm.
data = fixture();
data.cubes[2].visibility = false;
data.anims = [{name:'idle',length:0,loop:'loop',animators:{}}];
result = run(data);
assert.equal(result.error, undefined, result.error);
assert.equal(result.payload.arms.right, false);
assert.equal(result.payload.arms.left, true);
assert.equal(result.payload.item_model.group, 'group');

// Unsupported animated group still rejected.
data = fixture();
data.anims = [{name:'idle',length:0,loop:'loop',animators:{x:{name:'item_anchor',keyframes:[{channel:'rotation',time:0,data_points:[{x:'0',y:'0',z:'0'}]}]}}}];
assert.match(run(data).error, /Unsupported animated group/);

// Server transport capacity is 96 animations, not 3.
data = fixture();
data.anims = Array.from({length: 4}, (_, i) => ({ name: 'pose' + i, length: 0, loop: 'loop', animators: {} }));
assert.equal(run(data).error, undefined, 'four animations per model must export');
data.anims = Array.from({length: 97}, (_, i) => ({ name: 'pose' + i, length: 0, loop: 'loop', animators: {} }));
assert.match(run(data).error, /96/);
console.log('PASS: export pivot, v4 metadata, native sampling, restoration, rotation/length/scale/texture rejection, left arm tracks and arm presence');

if (process.argv[2]) {
    const bb=JSON.parse(fs.readFileSync(process.argv[2],'utf8'));
    const nodes=new Map();
    const rawGroups=bb.groups || [];
    const groups=rawGroups.map(g=>{const n={...g,parent:'root'};nodes.set(g.uuid,n);return n;});
    const cubes=bb.elements.filter(e=>e.type==='cube'||(!e.type&&e.from)).map(c=>{const n={...c,parent:'root'};nodes.set(c.uuid,n);return n;});
    function visit(list,parent){for(const entry of list){const node=nodes.get(typeof entry==='string'?entry:entry.uuid);if(!node)continue;node.parent=parent;if(typeof entry==='object')visit(entry.children||[],node);}}
    visit(bb.outliner,'root');
    const textures=bb.textures.map(t=>({...t,getDataURL(){return t.source;}}));
    // Real-model geometry/metadata smoke check only. Native curve execution requires live Blockbench.
    const anims=bb.animations.map(a=>({...a,animators:{}}));
    const actual=run({groups,cubes,textures,anims});
    assert.equal(actual.error,undefined,actual.error);
    assert.equal(actual.payload.item_model.group,'group');
    assert.equal(actual.payload.item_model.elements.length,19);
    assert.equal(actual.payload.arms.left,false,'this BBMODEL has no left arm mesh');
    assert.equal(actual.payload.arms.right,true);
    console.log('PASS: supplied BBMODEL read-only geometry smoke test (19 weapon cubes, group pivot, left arm absent)');
}
