#!/usr/bin/env python3
"""Plays Blaster Block on a real Android system through adb and reports what happened.

Run inside an emulator job. Everything it sees is written to the "out" folder.
"""
import json
import os
import re
import subprocess
import sys
import time

APP = 'com.mygames.gridburst'
ACTIVITY = APP + '/com.example.gridburst.MainActivity'
OUT = 'out'
N = 8
NONE, BACK, GEAR, CONTINUE, CLASSIC, LEVELS, SWAP, AGAIN, LEAVE, CLOSE, MUSIC, SOUND, VIBRATION, RESTART, HOME = range(15)
LEVEL = 100

report = {'checks': [], 'notes': []}
last_ui = None


def adb(*args, binary=False, timeout=90):
    result = subprocess.run(['adb'] + list(args), capture_output=True, timeout=timeout)
    return result.stdout if binary else result.stdout.decode('utf-8', 'replace')


def shell(command, **kw):
    return adb('shell', command, **kw)


def check(name, good, detail=''):
    report['checks'].append({'name': name, 'ok': bool(good), 'detail': str(detail)[:300]})
    print(('PASS ' if good else 'FAIL ') + name + ('  ' + str(detail)[:300] if detail else ''), flush=True)
    return good


def note(name, value):
    report['notes'].append({name: value})
    print('NOTE %s: %s' % (name, str(value)[:600]), flush=True)


def shot(name):
    data = adb('exec-out', 'screencap', '-p', binary=True)
    open(os.path.join(OUT, name + '.png'), 'wb').write(data)


def lines():
    return adb('logcat', '-d', '-v', 'raw', '-s', 'BlasterTest:D').splitlines()


def state():
    for line in reversed(lines()):
        if line.startswith('state '):
            head, saved = line.split(' game=')
            f = saved.split(';')
            return {
                'over': 'over=true' in head, 'won': 'won=true' in head, 'saved': saved,
                'board': [[int(f[1][r * N + c]) for c in range(N)] for r in range(N)],
                'piece': [int(f[2]), int(f[4]), int(f[6])], 'score': int(f[8]), 'combo': int(f[9]),
                'swaps': int(f[11]), 'moves': int(f[12]),
            }
    return None


def ui():
    global last_ui
    for line in reversed(lines()):
        if line.startswith('ui '):
            fields = dict(part.split('=', 1) for part in line.split() if '=' in part)
            buttons = {}
            for part in line.split():
                m = re.match(r'^(\d+):(-?\d+),(-?\d+)$', part)
                if m:
                    buttons[int(m.group(1))] = (int(m.group(2)), int(m.group(3)))
            last_ui = {'screen': int(fields['screen']), 'cell': float(fields['cell']), 'left': float(fields['left']),
                       'top': float(fields['top']), 'tray': float(fields['tray']), 'width': int(fields['width']),
                       'buttons': buttons}
            break
    return last_ui


def tap(button, wait=0.9, tries=6):
    for _ in range(tries):
        u = ui()
        if u and button in u['buttons']:
            x, y = u['buttons'][button]
            shell('input tap %d %d' % (x, y))
            time.sleep(wait)
            return True
        time.sleep(0.6)
    return False


def shapes():
    text = open('src/main/java/com/example/gridburst/Puzzle.java').read()
    block = text[text.index('SHAPES = {') + len('SHAPES = {'):text.index('// The awkward big ones') ]
    block = block[:block.rindex('};')]
    out = []
    for shape in re.findall(r'\{((?:\{\d,\d\},?)+)\}', block):
        out.append([(int(a), int(b)) for a, b in re.findall(r'\{(\d),(\d)\}', shape)])
    return out


SHAPES = shapes()


def fits(board, shape, r, c):
    return all(0 <= r + a < N and 0 <= c + b < N and not board[r + a][c + b] for a, b in shape)


def after(board, shape, r, c):
    """The board after putting a shape down, and how many lines that cleared."""
    new = [row[:] for row in board]
    for a, b in shape:
        new[r + a][c + b] = 1
    rows = [i for i in range(N) if all(new[i])]
    cols = [j for j in range(N) if all(new[i][j] for i in range(N))]
    for i in rows:
        new[i] = [0] * N
    for j in cols:
        for i in range(N):
            new[i][j] = 0
    return new, len(rows) + len(cols)


def choose(s, worst=False):
    best = None
    for slot, p in enumerate(s['piece']):
        if p < 0:
            continue
        shape = SHAPES[p]
        for r in range(N):
            for c in range(N):
                if not fits(s['board'], shape, r, c):
                    continue
                _, lines_cleared = after(s['board'], shape, r, c)
                touching = 0
                for a, b in shape:
                    for da, db in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                        y, x = r + a + da, c + b + db
                        if not (0 <= y < N and 0 <= x < N) or s['board'][y][x]:
                            touching += 1
                value = lines_cleared * 100 + touching * 5 + len(shape)
                if worst:
                    value = -value
                if best is None or value > best[0]:
                    best = (value, slot, r, c, lines_cleared)
    return best


def drag(u, shape, slot, r, c, during=None):
    cell = u['cell']
    wide = max(b for _, b in shape) + 1
    tall = max(a for a, _ in shape) + 1
    sx, sy = u['width'] / 3 * slot + u['width'] / 6, u['tray'] + cell * 1.2
    x, y = u['left'] + c * cell + wide * cell / 2, u['top'] + r * cell + tall * cell + cell
    moves = ['input motionevent DOWN %d %d' % (sx, sy)]
    for i in range(1, 5):
        moves.append('input motionevent MOVE %d %d' % (sx + (x - sx) * i / 4, sy + (y - sy) * i / 4))
    moves.append('sleep 0.2')
    moves.append('input motionevent MOVE %d %d' % (x + 2, y + 1))
    shell('; '.join(moves))
    if during:
        time.sleep(0.3)
        shot(during)
    shell('input motionevent UP %d %d' % (x + 2, y + 1))


def turn(worst=False, during=None, after_shot=None):
    """Makes one move through the touch screen and checks the app did exactly that."""
    s = state()
    move = choose(s, worst)
    if move is None:
        if s['swaps'] == 0:
            return 'stuck'
        tap(SWAP)
        return 'swapped'
    _, slot, r, c, cleared = move
    shape = SHAPES[s['piece'][slot]]
    expected, _ = after(s['board'], shape, r, c)
    drag(ui(), shape, slot, r, c, during)
    if after_shot:
        shot(after_shot + '_a')
        shot(after_shot + '_b')
    for _ in range(12):
        time.sleep(0.25)
        new = state()
        if new['moves'] == s['moves'] + 1:
            break
    else:
        shot('problem_not_placed_%d' % s['moves'])
        return 'not placed'
    same = all(bool(new['board'][i][j]) == bool(expected[i][j]) for i in range(N) for j in range(N))
    if not same:
        shot('problem_wrong_place_%d' % s['moves'])
        return 'wrong place'
    return 'cleared' if cleared else 'placed'


def focused():
    return shell('dumpsys window | grep -E "mCurrentFocus|mFocusedApp"').strip()


def launch():
    shell('am start -W -n ' + ACTIVITY)
    time.sleep(4)
    # A slow emulator sometimes shows "isn't responding" for its own apps; press Wait and carry on
    for _ in range(4):
        focus = focused()
        if 'Not Responding' not in focus or APP in focus:
            break
        note('dismissed a system dialog', focus)
        shell('input tap 300 %d' % (int(screen_height()) * 0.566))
        time.sleep(3)
        shell('am start -W -n ' + ACTIVITY)
        time.sleep(3)


def screen_height():
    return re.findall(r'\d+x(\d+)', shell('wm size'))[-1]


def prepare():
    os.makedirs(OUT, exist_ok=True)
    shell('setprop log.tag.BlasterTest DEBUG')
    shell('settings put secure immersive_mode_confirmations confirmed')
    shell('settings put system screen_off_timeout 1800000')
    shell('settings put global hide_error_dialogs 1')
    time.sleep(25)   # let the freshly started system settle down
    shell('input keyevent 82')
    adb('logcat', '-G', '16M')
    adb('logcat', '-c')
    installed = adb('install', '-r', sys.argv[1])
    check('app installs', 'Success' in installed, installed)


def full_test():
    launch()
    check('game is in front', APP in focused(), focused())
    shot('01_menu')
    u = ui()
    size = shell('wm size')
    note('screen', size.strip() + ' / view width %s cell %s' % (u and u['width'], u and u['cell']))
    check('menu shows play, levels, settings', u and all(b in u['buttons'] for b in (CLASSIC, LEVELS, GEAR)),
          u and u['buttons'])
    check('settings button is top right', u['buttons'][GEAR][0] > u['width'] * 0.8 and u['buttons'][GEAR][1] < u['width'] * 0.3,
          u['buttons'][GEAR])

    tap(GEAR)
    shot('02_settings')
    check('settings box opens', CLOSE in ui()['buttons'] and MUSIC in ui()['buttons'], ui()['buttons'])
    tap(CLOSE)

    check('play opens a game', tap(CLASSIC, wait=1.5) and state() is not None)
    shot('03_start')

    shell('screenrecord --time-limit 45 --size 540x1200 --bit-rate 3000000 /sdcard/play.mp4 > /dev/null 2>&1 &')
    results = {}
    for i in range(45):
        s = state()
        if s['over']:
            break
        move = choose(s)
        clears = move is not None and move[4] > 0
        outcome = turn(during='04_dragging' if i == 7 else None,
                       after_shot='05_blast%d' % results.get('cleared', 0) if clears and results.get('cleared', 0) < 3 else None)
        results[outcome] = results.get(outcome, 0) + 1
        if i == 20:
            shot('06_midgame')
    note('moves', results)
    check('every drag landed exactly where aimed', not results.get('not placed') and not results.get('wrong place'), results)
    check('lines were cleared', results.get('cleared', 0) > 3, results)
    shot('07_later')

    # leave with the phone's back button and come back
    before = state()['saved']
    shell('input keyevent 4')
    time.sleep(1.2)
    shot('08_menu_with_continue')
    check('back button goes to menu', ui()['screen'] == 0, ui())
    check('continue button is offered', CONTINUE in ui()['buttons'], ui()['buttons'])
    tap(CONTINUE, wait=1.5)
    check('continue gives the same game', state()['saved'] == before)

    # close the app completely and open it again
    shell('am force-stop ' + APP)
    time.sleep(1)
    adb('logcat', '-d', '-f', '/sdcard/first.txt')
    adb('logcat', '-c')
    launch()
    shot('09_reopened')
    check('after closing the app, continue is offered', CONTINUE in ui()['buttons'], ui()['buttons'])
    tap(CONTINUE, wait=1.5)
    now = state()
    check('after closing the app, the same game returns', now and now['saved'] == before,
          (before, now and now['saved']))

    # home button and return
    shell('input keyevent 3')
    time.sleep(2)
    launch()
    check('returns after the home button', APP in focused() and ui()['screen'] == 2, focused())
    shot('10_after_home')

    # settings during a game, switches
    tap(GEAR)
    shot('11_settings_in_game')
    tap(MUSIC)
    tap(SOUND)
    tap(VIBRATION)
    shot('12_switched_off')
    tap(CLOSE)
    sounds_before = sum(1 for l in lines() if l.startswith('sound '))
    turn()
    check('silent when sound is off', sum(1 for l in lines() if l.startswith('sound ')) == sounds_before)
    tap(GEAR)
    tap(MUSIC)
    tap(SOUND)
    tap(VIBRATION)
    tap(CLOSE)

    # play badly until the board is full
    for i in range(90):
        s = state()
        if s['over']:
            break
        if turn(worst=True) == 'stuck':
            break
    check('game ends when nothing fits', state()['over'], state()['saved'])
    time.sleep(0.4)
    shot('13_no_space')
    time.sleep(1.0)
    shot('14_falling')
    time.sleep(2.5)
    shot('15_game_over')
    check('play again button appears', tap(AGAIN, wait=1.5))
    check('play again starts fresh', state()['score'] == 0 and not state()['over'], state()['saved'])

    # levels
    shell('input keyevent 4')
    time.sleep(1)
    check('levels screen opens', tap(LEVELS, wait=1.2) and ui()['screen'] == 1)
    shot('16_levels')
    check('level 1 opens', tap(LEVEL + 1, wait=1.5) and ui()['screen'] == 2)
    shot('17_level1')
    for i in range(70):
        s = state()
        if s['won'] or s['over']:
            break
        turn()
    check('level 1 can be finished', state()['won'], state()['saved'])
    time.sleep(3.5)
    shot('18_level_done')
    check('next level button works', tap(AGAIN, wait=1.5) and not state()['won'])
    shot('19_level2')


def quick_test():
    """For old phones: adb there cannot hold a finger down, so only look and tap."""
    launch()
    check('game is in front', APP in focused(), focused())
    shot('01_menu')
    check('play opens a game', tap(CLASSIC, wait=2) and state() is not None)
    shot('02_start')
    u = ui()
    s = state()
    move = choose(s)
    _, slot, r, c, _ = move
    shape = SHAPES[s['piece'][slot]]
    cell = u['cell']
    wide = max(b for _, b in shape) + 1
    tall = max(a for a, _ in shape) + 1
    shell('input swipe %d %d %d %d 2500' % (
        u['width'] / 3 * slot + u['width'] / 6, u['tray'] + cell * 1.2,
        u['left'] + c * cell + wide * cell / 2, u['top'] + r * cell + tall * cell + cell))
    time.sleep(1.5)
    shot('03_placed')
    check('a block can be placed', state()['moves'] == 1, state()['saved'])
    tap(GEAR)
    shot('04_settings')
    tap(CLOSE)
    shell('input keyevent 4')
    time.sleep(1)
    tap(LEVELS, wait=1.5)
    shot('05_levels')


def finish():
    log = adb('logcat', '-d', timeout=180)
    first = shell('cat /sdcard/first.txt 2>/dev/null', timeout=180)
    everything = first + log
    crashes = [l for l in everything.splitlines() if 'FATAL EXCEPTION' in l or 'ANR in ' + APP in l
               or ('AndroidRuntime' in l and ' E ' in l)]
    check('no crash and no freeze', not crashes, crashes[:5])
    if crashes:
        i = everything.find('FATAL EXCEPTION')
        note('crash', everything[i:i + 4000])
    played = re.findall(r'sound (\w+) stream=(\d+) music=(\w+)', everything)
    note('sounds played', {name: sum(1 for p in played if p[0] == name) for name in sorted({p[0] for p in played})})
    check('sounds really play', played and all(int(p[1]) > 0 for p in played),
          [p for p in played if int(p[1]) == 0][:8])
    check('music plays', any(p[2] == 'true' for p in played))
    trouble = [l for l in everything.splitlines()
               if re.search(r'(SoundPool|MediaPlayer|AudioTrack).*(error|fail|unable)', l, re.I)]
    note('audio warnings', trouble[:10])
    speed = re.findall(r'speed average=([\d.]+)ms slowest=(\d+)ms', everything)
    if speed:
        averages = sorted(float(a) for a, _ in speed)
        note('time the game needs to draw a frame (ms)', 'typical %.1f, worst average %.1f, single slowest %d' % (
            averages[len(averages) // 2], averages[-1], max(int(b) for _, b in speed)))
    vibes = shell('dumpsys vibrator_manager 2>/dev/null | grep -c %s' % APP).strip()
    note('vibrations recorded by Android', vibes)
    note('memory', '\n'.join(l for l in shell('dumpsys meminfo ' + APP).splitlines() if 'TOTAL' in l))
    note('frames', '\n'.join(shell('dumpsys gfxinfo ' + APP).splitlines()[:25]))
    open(os.path.join(OUT, 'logcat.txt'), 'w').write(
        '\n'.join(l for l in everything.splitlines() if 'BlasterTest' in l or 'gridburst' in l or ' E ' in l)[-200000:])
    adb('pull', '/sdcard/play.mp4', os.path.join(OUT, 'play.mp4'))
    json.dump(report, open(os.path.join(OUT, 'report.json'), 'w'), indent=1)


def main():
    prepare()
    api = int(shell('getprop ro.build.version.sdk').strip())
    note('android api', api)
    try:
        if api >= 29:
            full_test()
            # the same screens on a small phone
            shell('am force-stop ' + APP)
            shell('wm size 720x1280')
            shell('wm density 320')
            time.sleep(3)
            global last_ui
            last_ui = None
            adb('logcat', '-d', '-f', '/sdcard/first.txt')
            adb('logcat', '-c')
            launch()
            shot('20_small_menu')
            tap(CONTINUE if CONTINUE in ui()['buttons'] else CLASSIC, wait=2)
            shot('21_small_game')
            result = turn(during='22_small_drag')
            check('placing works on a small screen', result in ('placed', 'cleared'), result)
            shell('wm size reset')
            shell('wm density reset')
        else:
            quick_test()
    except Exception as e:  # keep whatever was learnt
        import traceback
        check('test ran to the end', False, repr(e))
        note('traceback', traceback.format_exc())
        shot('99_error')
    finish()


main()
