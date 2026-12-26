import {
  Activity,
  ArrowLeftRight,
  BookOpen,
  Boxes,
  Brain,
  Cloud,
  Code2,
  Coffee,
  Database,
  GitBranch,
  Globe,
  Layers,
  Server,
  ShieldCheck,
  Terminal,
  Workflow,
  Zap,
} from "lucide-react";
import type { LucideIcon } from "lucide-react";

type TaskTypeIconSpec = {
  icon: LucideIcon;
  background: string;
};

// Dify-inspired solid icon palette, using the light-theme 500 color scale.
const TASK_TYPE_ICON_COLORS = {
  blue: "#2e90fa",
  cyan: "#06aed4",
  indigo: "#6172f3",
  violet: "#875bf7",
  green: "#17b26a",
  warning: "#f79009",
  gray: "#676f83",
} as const;

const DEFAULT_ICON: TaskTypeIconSpec = {
  icon: Workflow,
  background: TASK_TYPE_ICON_COLORS.gray,
};

// Keep colors semantic and consistent by node family, following Dify's
// workflow block palette rather than coupling node icons to the Yak-OPS brand.
const TASK_TYPE_ICON_MAP: Record<string, TaskTypeIconSpec> = {
  // Logic
  CONDITIONS: { icon: GitBranch, background: TASK_TYPE_ICON_COLORS.cyan },
  DEPENDENT: { icon: GitBranch, background: TASK_TYPE_ICON_COLORS.blue },
  SUB_WORKFLOW: { icon: Workflow, background: TASK_TYPE_ICON_COLORS.cyan },
  SWITCH: { icon: GitBranch, background: TASK_TYPE_ICON_COLORS.green },

  // Data integration
  DATA_QUALITY: { icon: ShieldCheck, background: TASK_TYPE_ICON_COLORS.green },
  DATA_SYNC: { icon: ArrowLeftRight, background: TASK_TYPE_ICON_COLORS.cyan },
  DATAX: { icon: ArrowLeftRight, background: TASK_TYPE_ICON_COLORS.cyan },
  SEATUNNEL: { icon: ArrowLeftRight, background: TASK_TYPE_ICON_COLORS.cyan },
  SQOOP: { icon: ArrowLeftRight, background: TASK_TYPE_ICON_COLORS.cyan },

  // Code and data processing
  SQL: { icon: Database, background: TASK_TYPE_ICON_COLORS.green },
  PROCEDURE: { icon: Code2, background: TASK_TYPE_ICON_COLORS.blue },
  JAVA: { icon: Coffee, background: TASK_TYPE_ICON_COLORS.blue },
  PYTHON: { icon: Code2, background: TASK_TYPE_ICON_COLORS.blue },
  SPARK: { icon: Zap, background: TASK_TYPE_ICON_COLORS.indigo },
  MR: { icon: Layers, background: TASK_TYPE_ICON_COLORS.indigo },

  // Network and streaming
  GRPC: { icon: Globe, background: TASK_TYPE_ICON_COLORS.violet },
  HTTP: { icon: Globe, background: TASK_TYPE_ICON_COLORS.violet },
  FLINK: { icon: Activity, background: TASK_TYPE_ICON_COLORS.cyan },
  FLINK_STREAM: { icon: Activity, background: TASK_TYPE_ICON_COLORS.cyan },
  DINKY: { icon: Server, background: TASK_TYPE_ICON_COLORS.cyan },
  K8S: { icon: Boxes, background: TASK_TYPE_ICON_COLORS.indigo },

  // Terminal
  SHELL: { icon: Terminal, background: TASK_TYPE_ICON_COLORS.gray },
  REMOTESHELL: { icon: Terminal, background: TASK_TYPE_ICON_COLORS.gray },
  HIVECLI: { icon: Terminal, background: TASK_TYPE_ICON_COLORS.gray },

  // Cloud and platform
  EMR: { icon: Cloud, background: TASK_TYPE_ICON_COLORS.indigo },
  EMR_SERVERLESS: { icon: Cloud, background: TASK_TYPE_ICON_COLORS.indigo },
  DMS: { icon: Database, background: TASK_TYPE_ICON_COLORS.green },
  DATA_FACTORY: { icon: Workflow, background: TASK_TYPE_ICON_COLORS.cyan },
  ALIYUN_SERVERLESS_SPARK: { icon: Cloud, background: TASK_TYPE_ICON_COLORS.indigo },

  // AI and data science
  JUPYTER: { icon: BookOpen, background: TASK_TYPE_ICON_COLORS.warning },
  MLFLOW: { icon: Brain, background: TASK_TYPE_ICON_COLORS.indigo },
  OPENMLDB: { icon: Database, background: TASK_TYPE_ICON_COLORS.green },
  DVC: { icon: Layers, background: TASK_TYPE_ICON_COLORS.blue },
  SAGEMAKER: { icon: Brain, background: TASK_TYPE_ICON_COLORS.indigo },
  KUBEFLOW: { icon: Workflow, background: TASK_TYPE_ICON_COLORS.indigo },
};

export function TaskTypeBadgeIcon({ taskType, size = 16 }: { taskType: string; size?: number }) {
  const normalized = taskType.trim().toUpperCase();
  const spec = TASK_TYPE_ICON_MAP[normalized] ?? DEFAULT_ICON;
  const Icon = spec.icon;
  const iconSize = size >= 24 ? 16 : size >= 20 ? 14 : Math.max(10, Math.round(size * 0.75));
  const radius = size >= 24 ? 8 : size >= 20 ? 6 : 5;

  return (
    <span
      aria-hidden="true"
      className="inline-flex shrink-0 items-center justify-center border-[0.5px] border-white/10 text-white"
      style={{
        width: size,
        height: size,
        borderRadius: radius,
        backgroundColor: spec.background,
        boxShadow:
          size >= 24 ? "0 2px 5px rgba(16, 24, 40, 0.16)" : "0 1px 2px rgba(16, 24, 40, 0.14)",
      }}
    >
      {normalized === "SQL" ? (
        <svg
          aria-hidden="true"
          width={iconSize}
          height={iconSize}
          viewBox="0 0 1024 1024"
          fill="none"
          xmlns="http://www.w3.org/2000/svg"
        >
          <path
            d="M268.8 460.8C262.4 454.4 243.2 454.4 224 448 172.8 435.2 147.2 422.4 153.6 396.8c0-25.6 25.6-44.8 64-44.8 44.8 0 64 19.2 70.4 57.6l44.8-12.8C326.4 345.6 281.6 313.6 211.2 313.6 140.8 320 108.8 345.6 102.4 396.8 102.4 441.6 128 467.2 198.4 486.4c0 0 6.4 0 6.4 0 12.8 0 19.2 6.4 25.6 6.4 44.8 12.8 64 32 64 51.2 0 32-25.6 51.2-70.4 51.2C172.8 595.2 147.2 576 140.8 524.8L89.6 537.6c12.8 64 57.6 102.4 134.4 96s115.2-32 121.6-89.6C345.6 505.6 320 473.6 268.8 460.8z"
            fill="currentColor"
          />
          <path
            d="M537.6 313.6C441.6 320 390.4 371.2 384 473.6c6.4 96 51.2 147.2 140.8 153.6l70.4 83.2 51.2-12.8L576 627.2c70.4-19.2 102.4-70.4 108.8-147.2C678.4 377.6 627.2 320 537.6 313.6zM531.2 595.2c-64-6.4-96-44.8-96-115.2 6.4-76.8 38.4-115.2 102.4-121.6 64 6.4 96 44.8 102.4 121.6C633.6 550.4 595.2 588.8 531.2 595.2z"
            fill="currentColor"
          />
          <path
            d="M780.8 588.8 780.8 320 736 320 736 627.2 947.2 627.2 947.2 588.8Z"
            fill="currentColor"
          />
        </svg>
      ) : normalized === "DEPENDENT" ? (
        <svg
          aria-hidden="true"
          width={iconSize}
          height={iconSize}
          viewBox="0 0 1024 1024"
          fill="none"
          xmlns="http://www.w3.org/2000/svg"
        >
          <path
            d="M576 256h448v64H576zM0 704h448v64H0z m256 256h768v64H256zM0 0h768v64H0z"
            fill="currentColor"
          />
          <path
            d="M704 0h64v192h-64zM256 832h64v192h-64zM0 0h64v768H0z m960 256h64v768h-64z m-658.748 0l480.666 480.683-45.252 45.252L256 301.26z"
            fill="currentColor"
          />
        </svg>
      ) : normalized === "SUB_WORKFLOW" ? (
        <svg
          aria-hidden="true"
          width={iconSize}
          height={iconSize}
          viewBox="0 0 1024 1024"
          fill="none"
          xmlns="http://www.w3.org/2000/svg"
        >
          <path
            d="M42.6496 341.3504A42.6496 42.6496 0 0 0 0 384v256a42.6496 42.6496 0 0 0 42.6496 42.6496h256a42.6496 42.6496 0 0 0 42.6496-42.6496v-85.3504H512v256a85.3504 85.3504 0 0 0 85.3504 85.3504h85.3504v85.3504a42.6496 42.6496 0 0 0 42.6496 42.6496h256a42.6496 42.6496 0 0 0 42.6496-42.6496v-256a42.6496 42.6496 0 0 0-42.6496-42.6496h-256a42.6496 42.6496 0 0 0-42.6496 42.6496v85.3504H604.16V213.3504h78.4384v85.3504a42.6496 42.6496 0 0 0 42.6496 42.6496h256a42.6496 42.6496 0 0 0 42.6496-42.6496v-256a42.6496 42.6496 0 0 0-42.6496-42.6496h-256a42.6496 42.6496 0 0 0-42.6496 42.6496V128h-85.3504A85.3504 85.3504 0 0 0 512 213.3504v256H341.3504V384a42.6496 42.6496 0 0 0-42.6496-42.6496zM256 426.6496v170.6496H85.3504V426.6496z m512-341.3504h170.6496V256H768zM768 768h170.6496v170.6496H768z"
            fill="currentColor"
          />
        </svg>
      ) : normalized === "SWITCH" ? (
        <svg
          aria-hidden="true"
          width={iconSize}
          height={iconSize}
          viewBox="0 0 1024 1024"
          fill="none"
          xmlns="http://www.w3.org/2000/svg"
        >
          <path
            d="M938.728542 177.940913a128.063937 128.063937 0 0 1 0 241.450882v561.919726a42.666979 42.666979 0 1 1-85.333959 0v-561.919726a128.063937 128.063937 0 0 1 0-241.471882V42.666979a42.666979 42.666979 0 1 1 85.333959 0V177.919913z m-383.999813 213.333896a128.063937 128.063937 0 0 1 0 241.449882v348.58683a42.666979 42.666979 0 1 1-85.333958 0V632.724691a128.063937 128.063937 0 0 1 0-241.449882V42.687979a42.666979 42.666979 0 1 1 85.333958 0v348.58683z m-383.999812 213.332896a128.063937 128.063937 0 0 1 0 241.471882v135.252934a42.666979 42.666979 0 1 1-85.333959 0V846.079587a128.063937 128.063937 0 0 1 0-241.492882V42.687979a42.666979 42.666979 0 1 1 85.333959 0v561.919726z m-42.66698 184.72491a63.999969 63.999969 0 1 0 0-127.999938 63.999969 63.999969 0 0 0 0 127.999938z m383.999813-213.332896a63.999969 63.999969 0 1 0 0-127.999938 63.999969 63.999969 0 0 0 0 127.999938z m383.999812-213.332896a63.999969 63.999969 0 1 0 0-127.999938 63.999969 63.999969 0 0 0 0 127.999938z"
            fill="currentColor"
          />
        </svg>
      ) : normalized === "PYTHON" ? (
        <svg
          aria-hidden="true"
          width={iconSize}
          height={iconSize}
          viewBox="0 0 1029 1024"
          fill="none"
          xmlns="http://www.w3.org/2000/svg"
        >
          <path
            d="M610.56 7.68l38.4 8.533333 31.146667 11.093334 25.173333 12.8 19.2 13.653333 14.506667 14.506667 10.666666 14.506666 6.826667 14.08 4.266667 12.8 1.706666 11.093334 0.853334 8.533333-0.426667 5.546667V362.666667l-2.133333 26.88-5.546667 23.466666-8.96 19.626667-11.093333 16.213333-12.8 13.226667-14.08 10.666667-14.933334 8.106666-14.933333 5.973334-14.08 4.266666-12.8 2.986667-11.093333 1.706667-8.96 0.853333H376.746667l-29.44 2.133333-25.173334 5.973334-21.333333 9.386666-17.493333 11.52-14.08 13.653334-11.52 14.933333-8.533334 15.36-6.4 15.786667-4.266666 14.933333-2.986667 13.653333-1.706667 11.52-0.853333 8.96v130.56H137.813333l-8.96-1.28-11.946666-2.986666-13.653334-5.12-14.933333-7.68-15.36-11.093334-15.36-15.36-14.933333-19.626666-13.653334-25.173334-11.946666-31.146666-8.96-37.546667-5.973334-44.8L0 510.72l2.56-52.053333 6.826667-44.373334 10.24-37.12 13.653333-30.293333 15.36-24.32 17.066667-18.773333 17.92-14.08 17.92-10.24 17.066666-6.826667 15.36-4.266667 13.653334-2.133333 10.24-0.426667h6.826666l2.56 0.426667h348.16v-35.413333H266.24l-0.426667-117.333334-0.853333-15.786666 2.133333-14.506667 4.693334-13.226667 7.253333-11.946666 10.666667-11.093334 13.226666-9.813333 16.213334-8.533333 18.773333-7.68 21.76-6.4 24.746667-5.12 27.306666-4.266667 30.293334-2.56 32.853333-1.706667 35.84-0.853333 54.186667 2.133333 45.653333 5.546667z m-268.8 84.48l-9.813333 14.08-3.413334 17.493333 3.413334 17.493334 9.813333 14.506666 14.08 9.386667 17.493333 3.84 17.493334-3.84 14.08-9.386667 9.813333-14.506666 3.413333-17.493334-3.413333-17.493333-9.813333-14.08-14.08-9.386667-17.493334-3.84-17.493333 3.84-14.08 9.386667zM900.266667 260.693333l11.946666 2.56 13.653334 5.12 14.933333 7.68 15.36 11.52 15.36 14.933334 14.933333 20.053333 13.653334 25.173333 11.946666 31.146667 8.96 37.546667 5.973334 44.373333 2.133333 52.48-2.56 52.48-6.826667 44.373333-10.24 36.693334-13.653333 30.293333-15.36 24.32-17.066667 19.2-17.92 14.08-17.92 10.24-17.066666 6.826667-15.36 3.84-13.653334 2.133333-10.24 0.853333-6.826666-0.426666h-350.72v34.986666h249.173333l0.426667 117.76 0.853333 15.36-2.133333 14.506667-4.693334 13.226667-7.253333 12.373333-10.666667 10.666667-13.226666 10.24-16.213334 8.533333-18.773333 7.253333-21.76 6.4-24.746667 5.546667-27.306666 3.84-30.293334 2.986667-32.853333 1.706666-35.84 0.426667-54.186667-1.706667-45.653333-5.973333-38.4-8.533333-31.146667-10.666667-25.173333-12.8-19.2-14.08-14.506667-14.506667-10.666666-14.506666-6.826667-14.08-4.266667-12.8-1.706666-10.666667-0.853334-8.533333 0.426667-5.546667v-227.84l2.133333-27.306667 5.546667-23.04 8.96-19.626666 11.093333-16.213334 12.8-13.653333 14.08-10.24 14.933334-8.533333 14.933333-5.973334 14.08-4.266666 12.8-2.56 11.093333-1.706667 8.96-0.853333 5.546667-0.426667h249.173333l29.44-2.133333 25.173334-5.973334 21.333333-8.96 17.493333-11.946666 14.08-13.653334 11.52-14.933333 8.533334-15.36 6.4-15.36 4.266666-14.933333 2.986667-13.653334 1.706667-11.946666 0.853333-8.96V258.986667h89.173333l5.973334 0.426666 8.96 1.28z m-276.053334 608l-9.813333 14.08-3.413333 17.493334 3.413333 17.493333 9.813333 14.08 14.08 9.813333 17.493334 3.413334 17.493333-3.413334 14.08-9.813333 9.813333-14.08 3.413334-17.493333-3.413334-17.493334-9.813333-14.08-14.08-9.813333-17.493333-3.413333-17.493334 3.413333-14.08 9.813333z"
            fill="currentColor"
          />
        </svg>
      ) : normalized === "JAVA" ? (
        <svg
          aria-hidden="true"
          width={iconSize}
          height={iconSize}
          viewBox="0 0 1024 1024"
          fill="none"
          xmlns="http://www.w3.org/2000/svg"
        >
          <path
            d="M377.642667 791.893333s-39.125333 22.784 27.861333 30.464c81.152 9.301333 122.624 7.978667 212.010667-9.002666 0 0 23.552 14.762667 56.362666 27.562666-200.490667 85.888-453.674667-5.034667-296.234666-49.024m-24.533334-112.085333s-43.861333 32.469333 23.125334 39.424c86.698667 8.917333 155.136 9.685333 273.621333-13.141333 0 0 16.384 16.597333 42.112 25.685333-242.304 70.869333-512.298667 5.546667-338.858667-51.968m206.506667-190.208c49.408 56.874667-12.970667 108.074667-12.970667 108.074667s125.397333-64.768 67.797334-145.834667c-53.802667-75.605333-95.061333-113.152 128.298666-242.688 0-0.042667-350.549333 87.509333-183.125333 280.448m265.130667 385.237333s28.970667 23.850667-31.872 42.282667c-115.712 35.072-481.621333 45.610667-583.210667 1.408-36.522667-15.914667 32-37.973333 53.504-42.581333 22.485333-4.864 35.328-3.968 35.328-3.968-40.661333-28.629333-262.656 56.192-112.768 80.512 408.746667 66.261333 745.045333-29.866667 639.018667-77.653334M396.458667 563.626667s-186.112 44.202667-65.877334 60.245333c50.730667 6.784 151.936 5.248 246.186667-2.645333 77.056-6.485333 154.368-20.352 154.368-20.352s-27.178667 11.605333-46.848 25.045333c-188.970667 49.706667-554.069333 26.581333-448.938667-24.234667 88.832-42.922667 161.109333-38.058667 161.109334-38.058666m333.824 186.624c192.128-99.84 103.296-195.797333 41.301333-182.826667-15.146667 3.157333-21.973333 5.888-21.973333 5.888s5.632-8.832 16.426666-12.672c122.666667-43.136 217.002667 127.189333-39.594666 194.645333 0-0.042667 2.986667-2.645333 3.84-5.034666M614.442667 0s106.410667 106.410667-100.906667 270.08c-166.229333 131.285333-37.888 206.165333-0.042667 291.669333-97.024-87.594667-168.234667-164.608-120.490666-236.330666 70.144-105.344 264.405333-156.373333 221.44-325.418667M415.317333 1020.757333c184.405333 11.818667 467.584-6.528 474.282667-93.781333 0 0-12.885333 33.066667-152.405333 59.349333-157.354667 29.610667-351.530667 26.154667-466.645334 7.168 0-0.042667 23.594667 19.498667 144.768 27.264"
            fill="currentColor"
          />
        </svg>
      ) : normalized === "HTTP" ? (
        <svg
          aria-hidden="true"
          width={iconSize}
          height={iconSize}
          viewBox="0 0 1024 1024"
          fill="none"
          xmlns="http://www.w3.org/2000/svg"
        >
          <path
            d="M192 469.333h-85.333V384h-64v256h64V533.333H192V640h64V384h-64v85.333zM298.667 448h64v192h64V448h64v-64h-192v64z m234.666 0h64v192h64V448h64v-64h-192v64z m384-64H768v256h64v-85.333h85.333c36.267 0 64-27.734 64-64V448c0-36.267-27.733-64-64-64z m0 106.667H832V448h85.333v42.667z"
            fill="currentColor"
          />
        </svg>
      ) : normalized === "CONDITIONS" ? (
        <svg
          aria-hidden="true"
          width={iconSize}
          height={iconSize}
          viewBox="0 0 1024 1024"
          fill="none"
          xmlns="http://www.w3.org/2000/svg"
        >
          <path
            d="M597.358 218.697a47.982 47.982 0 0 1 0-96.036h213.284c26.551 0 48.055 21.504 48.055 47.981V384a47.982 47.982 0 0 1-96.036 0v-97.426L537.234 512l225.427 225.426V640a47.982 47.982 0 1 1 96.036 0v213.358a47.982 47.982 0 0 1-48.055 47.981H597.358a47.982 47.982 0 0 1 0-95.963h97.426L449.463 559.982H128a47.982 47.982 0 1 1 0-95.964h321.463l245.321-245.32h-97.426z"
            fill="currentColor"
          />
        </svg>
      ) : (
        <Icon size={iconSize} strokeWidth={2.1} aria-hidden="true" />
      )}
    </span>
  );
}
