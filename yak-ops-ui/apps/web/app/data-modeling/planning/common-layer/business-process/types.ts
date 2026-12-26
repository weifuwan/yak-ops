export interface BusinessProcessFilters {
  enShortName: string;
  enName: string;
  cnName: string;
  dataDomainId: string;
  createBy: string;
}

export interface BusinessProcessSelectOption {
  value: string;
  label: string;
}

export interface BusinessProcessFormValues {
  enShortName: string;
  enName: string;
  cnName: string;
  dataDomainId: string;
  remark: string;
}

export const BUSINESS_PROCESS_PAGE_SIZE = 10;

export const EMPTY_FILTERS: BusinessProcessFilters = {
  enShortName: "",
  enName: "",
  cnName: "",
  dataDomainId: "",
  createBy: "",
};

export const EMPTY_FORM: BusinessProcessFormValues = {
  enShortName: "",
  enName: "",
  cnName: "",
  dataDomainId: "",
  remark: "",
};

