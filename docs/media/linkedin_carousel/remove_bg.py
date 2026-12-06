import urllib.request
import json
import ssl
import time

# Disable SSL verification for simplicity
ssl._create_default_https_context = ssl._create_unverified_context

# User's specific face image
img_url = "https://sivasub.com/content/images/size/w400/2025/06/1744545425500-5.jpg"
output_filename = "siva_transparent.png"

print(f"Submitting URL -> {img_url}")

payload = {
  "data": [
    {
      "path": img_url,
      "meta": { "_type": "gradio.FileData" }
    }
  ]
}

url_post = "https://not-lain-background-removal.hf.space/gradio_api/call/image"
data = json.dumps(payload).encode('utf-8')
req = urllib.request.Request(url_post, data=data, headers={'Content-Type': 'application/json'})

try:
    with urllib.request.urlopen(req) as response:
        resp_data = json.loads(response.read().decode('utf-8'))
        event_id = resp_data.get('event_id')
        print(f"Got Event ID: {event_id}")

        # Poll for result
        url_get = f"https://not-lain-background-removal.hf.space/gradio_api/call/image/{event_id}"
        
        max_retries = 30 # Increased timeout
        for i in range(max_retries):
            try:
                with urllib.request.urlopen(url_get) as stream:
                    for line in stream:
                        decoded = line.decode('utf-8').strip()
                        if decoded.startswith("data: "):
                            json_str = decoded[6:]
                            try:
                                result_data = json.loads(json_str)
                                if isinstance(result_data, list) and len(result_data) > 0:
                                    file_info = result_data[0]
                                    output_url = file_info.get('url')
                                    if output_url:
                                        print(f"Output URL: {output_url}")
                                        print("Downloading result...")
                                        with urllib.request.urlopen(output_url) as img_resp:
                                            with open(output_filename, "wb") as f_out:
                                                f_out.write(img_resp.read())
                                        print(f"Success! Saved to {output_filename}")
                                        exit(0)
                            except json.JSONDecodeError:
                                pass
            except Exception as e:
                print(f"Polling error (retrying): {e}")
                
            time.sleep(2)
            print(".", end="", flush=True)

except Exception as e:
    print(f"Fatal Error: {e}")
