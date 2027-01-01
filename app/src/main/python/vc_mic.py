import asyncio
import threading
import queue
import os
from pyrogram import Client
from pytgcalls import PyTgCalls
from pytgcalls.types import MediaStream, AudioQuality

audio_queue = queue.Queue(maxsize=25)
is_running = False

def push_audio_chunk(pcm_bytes):
    if is_running:
        try:
            audio_queue.put_nowait(bytes(pcm_bytes))
        except queue.Full:
            pass

async def _run_vc(api_id, api_hash, session_string, chat_id):
    global is_running
    app = Client("daddy_mic", api_id=int(api_id), api_hash=api_hash, session_string=session_string)
    calls = PyTgCalls(app)
    await app.start()
    await calls.start()

    pipe_path = "/data/data/com.custom.vcmic/cache/mic_stream.pcm"
    if os.path.exists(pipe_path):
        os.remove(pipe_path)
    os.mkfifo(pipe_path)

    def writer_thread():
        with open(pipe_path, "wb", buffering=0) as f:
            while is_running:
                try:
                    data = audio_queue.get(timeout=0.5)
                    f.write(data)
                except queue.Empty:
                    f.write(b"\x00" * 1920)

    is_running = True
    threading.Thread(target=writer_thread, daemon=True).start()

    target = int(chat_id) if str(chat_id).lstrip("-").isdigit() else chat_id
    await calls.play(
        target,
        MediaStream(
            pipe_path,
            audio_parameters=AudioQuality.HIGH,
            video_flags=MediaStream.Flags.IGNORE
        )
    )
    while is_running:
        await asyncio.sleep(1)

    await calls.leave_call(target)
    await app.stop()

def start_vc_bot(api_id, api_hash, session_string, chat_id):
    loop = asyncio.new_event_loop()
    asyncio.set_event_loop(loop)
    loop.run_until_complete(_run_vc(api_id, api_hash, session_string, chat_id))

def stop_vc_bot():
    global is_running
    is_running = False
    
