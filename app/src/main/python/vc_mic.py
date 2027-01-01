import asyncio
import threading
import queue
from pyrogram import Client
from pyrogram.errors import SessionPasswordNeeded

audio_queue = queue.Queue(maxsize=30)
is_running = False
client = None
phone_code_hash = None
loop = asyncio.new_event_loop()

def _start_loop():
    asyncio.set_event_loop(loop)
    loop.run_forever()

threading.Thread(target=_start_loop, daemon=True).start()

def push_audio_chunk(pcm_bytes):
    if is_running:
        try:
            audio_queue.put_nowait(bytes(pcm_bytes))
        except queue.Full:
            pass

async def _send_otp(api_id, api_hash, phone):
    global client, phone_code_hash
    work_dir = "/data/data/com.custom.vcmic/files"
    client = Client("daddy_user", api_id=int(api_id), api_hash=api_hash, workdir=work_dir)
    await client.connect()
    sent = await client.send_code(phone)
    phone_code_hash = sent.phone_code_hash
    return "OTP_SENT"

def send_otp(api_id, api_hash, phone):
    fut = asyncio.run_coroutine_threadsafe(_send_otp(api_id, api_hash, phone), loop)
    return fut.result(timeout=30)

async def _verify_otp(phone, code, password=""):
    global client, phone_code_hash
    try:
        await client.sign_in(phone, phone_code_hash, code)
    except SessionPasswordNeeded:
        if not password:
            return "NEED_2FA"
        await client.check_password(password)
    session_str = await client.export_session_string()
    await client.disconnect()
    return "OK:" + session_str

def verify_otp(phone, code, password=""):
    fut = asyncio.run_coroutine_threadsafe(_verify_otp(phone, code, password), loop)
    return fut.result(timeout=30)

async def _run_vc(api_id, api_hash, session_string, chat_id):
    global is_running
    app = Client("daddy_vc", api_id=int(api_id), api_hash=api_hash, session_string=session_string)
    await app.start()
    is_running = True
    while is_running:
        try:
            _ = audio_queue.get(timeout=0.5)
        except queue.Empty:
            pass
    await app.stop()

def start_vc_bot(api_id, api_hash, session_string, chat_id):
    asyncio.run_coroutine_threadsafe(_run_vc(api_id, api_hash, session_string, chat_id), loop)

def stop_vc_bot():
    global is_running
    is_running = False
    
