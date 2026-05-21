import re
def clean_code(raw_text: str) -> str:
    cleaned_text = re.sub(r'<[^>]*[｜▁][^>]*>', '', raw_text)
    backticks = "```" 
    pattern = backticks + r'(?:java)?\s*(.*?)' + backticks
    match = re.search(pattern, cleaned_text, re.DOTALL | re.IGNORECASE)
    if match:
        code = match.group(1).strip()
    else:
        start_match = re.search(r'(package\s+|import\s+|public\s+class\s+)', cleaned_text, re.IGNORECASE)
        if start_match:
            code = cleaned_text[start_match.start():].strip()
        else:
            code = cleaned_text.strip()
    
    code = code.replace(backticks, "")
    last_brace_idx = code.rfind('}')
    if last_brace_idx != -1:
        code = code[:last_brace_idx + 1]
        
    open_braces = code.count('{')
    close_braces = code.count('}')
    if open_braces > close_braces:
        code += "\n" + "}\n" * (open_braces - close_braces)
            
    return code.strip()

with open('arena/logs/20260518_191844_session/match_1/CodeGemmaBot_raw_response.txt', 'r') as f:
    text = f.read()

print("LEN:", len(clean_code(text)))
print("CODE:\n", clean_code(text))
