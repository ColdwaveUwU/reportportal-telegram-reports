import { RuleDetails } from './ruleSettings';

export interface Attribute {
  key?: string | null;
  value: string;
}

export interface Rule {
  /** Absent until the rule is saved. */
  id?: number;
  ruleName: string;
  type: string;
  enabled: boolean;
  sendCase: string;
  launchNames: string[];
  attributes: Attribute[];
  attributesOperator: string;
  ruleDetails: RuleDetails;
}

export interface Launch {
  id: number;
  name: string;
  number: number;
  status?: string;
  attributes?: Attribute[];
}
