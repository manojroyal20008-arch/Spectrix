param(
    [ValidateSet("coco8", "coco128")]
    [string]$Dataset = "coco128",
    [ValidateRange(1, 1000)]
    [int]$Epochs = 10
)

$ErrorActionPreference = "Stop"

Push-Location -LiteralPath $PSScriptRoot
try {
    $pythonCommand = Get-Command python -ErrorAction SilentlyContinue
    if (-not $pythonCommand) {
        throw "Python was not found. Install Python 3.10 or newer, then rerun this script."
    }
    $python = $pythonCommand.Source

    & $python -m pip show ultralytics *> $null
    if ($LASTEXITCODE -ne 0) {
        Write-Host "Installing the small Ultralytics training dependency..."
        & $python -m pip install ultralytics
        if ($LASTEXITCODE -ne 0) {
            throw "Could not install Ultralytics. Check your Python and internet connection."
        }
    }

    $trainingCode = @"
from ultralytics import YOLO

dataset = "$Dataset" + ".yaml"
model = YOLO("yolov8n.pt")
model.train(data=dataset, epochs=$Epochs, imgsz=640, project="runs/spectrix", name="$Dataset", exist_ok=True)
trained = YOLO("runs/spectrix/$Dataset/weights/best.pt")
trained.export(format="onnx", imgsz=640, opset=12, dynamic=False, simplify=False)
"@

    Write-Host "Training YOLOv8n on the $Dataset sample dataset ($Epochs epochs)..."
    & $python -c $trainingCode
    if ($LASTEXITCODE -ne 0) {
        throw "Training or ONNX export failed. See the error above."
    }

    $onnxPath = Join-Path $PWD "runs\spectrix\$Dataset\weights\best.onnx"
    if (-not (Test-Path -LiteralPath $onnxPath)) {
        throw "Training finished without the expected ONNX file: $onnxPath"
    }

    $modelsDirectory = Join-Path $PSScriptRoot "models"
    New-Item -ItemType Directory -Path $modelsDirectory -Force | Out-Null
    $destination = Join-Path $modelsDirectory "yolov8n.onnx"
    Copy-Item -LiteralPath $onnxPath -Destination $destination -Force
    Write-Host "Model ready: $destination"
    Write-Host "Restart the backend to load the newly trained model."
}
finally {
    Pop-Location
}
